package com.worldmapper;

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.zip.GZIPOutputStream;

@Slf4j
@PluginDescriptor(
		name = "World Mapper",
		description = "Records tile data for the entire game world",
		tags = {"map", "tiles", "world", "recording"}
)
public class WorldMapperPlugin extends Plugin {
	@Inject
	private Client client;

	@Inject
	private WorldMapperConfig config;

	private final Gson gson = new GsonBuilder().create();
	private final Map<Integer, RegionMetadata> recordedRegions = new HashMap<>();
	private Path dataDirectory;
	private boolean isRecording = false;
	private int tickCounter = 0;
	private int lastRecordedRegion = -1;

	@Override
	protected void startUp() throws Exception {
		// Create organized data directory structure
		dataDirectory = Paths.get(System.getProperty("user.home"), ".runelite", "world-mapper-data");
		Files.createDirectories(dataDirectory);
		Files.createDirectories(dataDirectory.resolve("regions"));
		Files.createDirectories(dataDirectory.resolve("metadata"));

		// Load metadata about recorded regions
		loadRecordedRegionsMetadata();

		log.info("World Mapper started. Data directory: {}", dataDirectory);
		log.info("Currently have {} regions recorded", recordedRegions.size());
		log.info("Scan interval: {} ticks", config.scanInterval());
		log.info("Record objects: {}", config.recordObjects());
	}

	@Override
	protected void shutDown() throws Exception {
		isRecording = false;
		log.info("World Mapper stopped");
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.getGameState() == GameState.LOGGED_IN) {
			isRecording = true;
			tickCounter = 0;
			log.info("Started recording - player logged in");
		} else if (event.getGameState() == GameState.LOGIN_SCREEN ||
				event.getGameState() == GameState.HOPPING) {
			isRecording = false;
			log.info("Stopped recording - game state: {}", event.getGameState());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!isRecording) {
			return;
		}

		tickCounter++;

		// Only scan at the configured interval
		if (tickCounter % config.scanInterval() != 0) {
			return;
		}

		Player localPlayer = client.getLocalPlayer();
		if (localPlayer == null) {
			return;
		}

		WorldPoint playerLocation = localPlayer.getWorldLocation();
		int playerRegionId = getRegionId(playerLocation.getX(), playerLocation.getY());

		// Debug logging
		if (playerRegionId != lastRecordedRegion) {
			log.debug("Player in region {} (X:{}, Y:{}, World: {},{},{})",
					playerRegionId,
					(playerRegionId >> 8) & 0xFF,
					playerRegionId & 0xFF,
					playerLocation.getX(),
					playerLocation.getY(),
					playerLocation.getPlane());
			lastRecordedRegion = playerRegionId;
		}

		// Check if we should record this region
		if (shouldRecordRegion(playerRegionId)) {
			log.info("Attempting to record region {}", playerRegionId);
			recordRegion(playerRegionId);
		}
	}

	private int getRegionId(int worldX, int worldY) {
		int regionX = worldX >> 6; // Divide by 64
		int regionY = worldY >> 6; // Divide by 64
		return (regionX << 8) | regionY;
	}

	private boolean shouldRecordRegion(int regionId) {
		RegionMetadata metadata = recordedRegions.get(regionId);

		if (metadata == null) {
			log.debug("Region {} not recorded before, checking if fully loaded", regionId);
			return isRegionFullyLoaded(regionId);
		}

		// Check if we should re-scan (for updates)
		if (config.enableRescanning()) {
			long daysSinceLastScan = (System.currentTimeMillis() - metadata.timestamp) / (1000L * 60 * 60 * 24);
			if (daysSinceLastScan >= config.rescanIntervalDays()) {
				log.debug("Region {} needs rescan (last scan {} days ago)", regionId, daysSinceLastScan);
				return isRegionFullyLoaded(regionId);
			}
		}

		return false;
	}

	private boolean isRegionFullyLoaded(int regionId) {
		Scene scene = client.getScene();
		if (scene == null) {
			log.debug("Scene is null");
			return false;
		}

		Tile[][][] tiles = scene.getTiles();
		if (tiles == null) {
			log.debug("Tiles array is null");
			return false;
		}

		int regionX = (regionId >> 8) & 0xFF;
		int regionY = regionId & 0xFF;
		int regionBaseX = regionX << 6; // Multiply by 64
		int regionBaseY = regionY << 6; // Multiply by 64

		int sceneBaseX = client.getBaseX();
		int sceneBaseY = client.getBaseY();

		// Calculate where this region appears in the scene
		int regionStartSceneX = regionBaseX - sceneBaseX;
		int regionStartSceneY = regionBaseY - sceneBaseY;

		// Check if the entire region (64x64) is within the loaded scene (104x104)
		// We need a margin because edge regions might not be fully loaded
		if (regionStartSceneX < 0 || regionStartSceneX + 64 > 104 ||
				regionStartSceneY < 0 || regionStartSceneY + 64 > 104) {
			log.debug("Region {} not fully within scene bounds (scene offset: {}, {})",
					regionId, regionStartSceneX, regionStartSceneY);
			return false;
		}

		// Additional check: is the player close enough to the center of this region?
		Player localPlayer = client.getLocalPlayer();
		if (localPlayer != null) {
			WorldPoint playerLoc = localPlayer.getWorldLocation();
			int regionCenterX = regionBaseX + 32;
			int regionCenterY = regionBaseY + 32;
			int distance = Math.max(Math.abs(playerLoc.getX() - regionCenterX),
					Math.abs(playerLoc.getY() - regionCenterY));

			// Only record if player is within 40 tiles of region center
			if (distance > 40) {
				log.debug("Region {} too far from player (distance: {})", regionId, distance);
				return false;
			}
		}

		// Sample tiles to verify the region is actually loaded
		int sampleCount = 0;
		int validTiles = 0;

		// Check plane 0 (ground level) - most important
		if (tiles[0] != null) {
			// Sample every 8th tile
			for (int x = 0; x < 64; x += 8) {
				for (int y = 0; y < 64; y += 8) {
					int sceneX = regionStartSceneX + x;
					int sceneY = regionStartSceneY + y;

					if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
						sampleCount++;
						Tile tile = tiles[0][sceneX][sceneY];
						if (tile != null) {
							// Check if tile has any data
							if (tile.getSceneTilePaint() != null ||
									tile.getSceneTileModel() != null ||
									tile.getWallObject() != null ||
									tile.getGameObjects() != null) {
								validTiles++;
							}
						}
					}
				}
			}
		}

		boolean fullyLoaded = sampleCount > 0 && ((double) validTiles / sampleCount) >= 0.5;

		if (!fullyLoaded) {
			log.debug("Region {} not fully loaded (valid tiles: {}/{})",
					regionId, validTiles, sampleCount);
		}

		return fullyLoaded;
	}

	private void recordRegion(int regionId) {
		try {
			int regionX = (regionId >> 8) & 0xFF;
			int regionY = regionId & 0xFF;

			log.info("Recording region {} at ({}, {})", regionId, regionX, regionY);

			RegionData regionData = new RegionData();
			regionData.regionId = regionId;
			regionData.regionX = regionX;
			regionData.regionY = regionY;
			regionData.timestamp = System.currentTimeMillis();
			regionData.tiles = new ArrayList<>();

			Scene scene = client.getScene();
			if (scene == null) {
				log.error("Scene is null, cannot record");
				return;
			}

			Tile[][][] tiles = scene.getTiles();
			if (tiles == null) {
				log.error("Tiles is null, cannot record");
				return;
			}

			int regionBaseX = regionX << 6; // Multiply by 64
			int regionBaseY = regionY << 6; // Multiply by 64
			int sceneBaseX = client.getBaseX();
			int sceneBaseY = client.getBaseY();

			int tileCount = 0;
			int processedTiles = 0;

			// Iterate through all tiles in the region
			for (int plane = 0; plane < 4; plane++) {
				if (tiles[plane] == null) {
					continue;
				}

				for (int x = 0; x < 64; x++) {
					for (int y = 0; y < 64; y++) {
						processedTiles++;
						int worldX = regionBaseX + x;
						int worldY = regionBaseY + y;
						int sceneX = worldX - sceneBaseX;
						int sceneY = worldY - sceneBaseY;

						if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
							Tile tile = tiles[plane][sceneX][sceneY];
							if (tile != null) {
								TileData tileData = extractTileData(tile, worldX, worldY, plane);
								if (tileData != null && (tileData.rgb != 0 || tileData.texture != 0 ||
										tileData.hasModel || tileData.objects != null)) {
									regionData.tiles.add(tileData);
									tileCount++;
								}
							}
						}
					}
				}
			}

			log.info("Processed {} tiles, found {} with data", processedTiles, tileCount);

			// Save if we got reasonable data
			if (tileCount > 50) {  // Lower threshold since some regions might be sparse
				saveRegionData(regionData);

				// Update metadata
				RegionMetadata metadata = new RegionMetadata();
				metadata.regionId = regionId;
				metadata.regionX = regionX;
				metadata.regionY = regionY;
				metadata.timestamp = regionData.timestamp;
				metadata.tileCount = tileCount;
				recordedRegions.put(regionId, metadata);
				saveMetadata();

				log.info("Successfully recorded region {} with {} tiles", regionId, tileCount);
			} else {
				log.warn("Region {} has insufficient data ({} tiles), not saving", regionId, tileCount);
			}

		} catch (Exception e) {
			log.error("Error recording region {}: ", regionId, e);
		}
	}

	private TileData extractTileData(Tile tile, int worldX, int worldY, int plane) {
		TileData data = new TileData();
		data.x = worldX;
		data.y = worldY;
		data.z = plane;

		// Get render level
		data.renderLevel = tile.getRenderLevel();

		// Get tile paint
		SceneTilePaint paint = tile.getSceneTilePaint();
		if (paint != null) {
			data.texture = paint.getTexture();
			data.rgb = paint.getRBG();
		}

		// Get tile model
		SceneTileModel model = tile.getSceneTileModel();
		if (model != null) {
			data.hasModel = true;
		}

		if (config.recordObjects()) {
			// Record game objects
			GameObject[] gameObjects = tile.getGameObjects();
			if (gameObjects != null) {
				data.objects = new ArrayList<>();
				for (GameObject obj : gameObjects) {
					if (obj != null) {
						ObjectData objData = new ObjectData();
						objData.id = obj.getId();
						objData.orientation = obj.getOrientation();
						data.objects.add(objData);
					}
				}
			}

			// Record wall
			WallObject wall = tile.getWallObject();
			if (wall != null) {
				data.wall = new ObjectData();
				data.wall.id = wall.getId();
				data.wall.orientation = wall.getOrientationA();
			}

			// Record decoration
			DecorativeObject decorative = tile.getDecorativeObject();
			if (decorative != null) {
				data.decoration = new ObjectData();
				data.decoration.id = decorative.getId();
			}

			// Record ground object
			GroundObject ground = tile.getGroundObject();
			if (ground != null) {
				data.groundObject = new ObjectData();
				data.groundObject.id = ground.getId();
			}
		}

		return data;
	}

	private void saveRegionData(RegionData regionData) throws IOException {
		Path regionXDir = dataDirectory.resolve("regions").resolve(String.valueOf(regionData.regionX));
		Files.createDirectories(regionXDir);

		Path regionFile = regionXDir.resolve(String.format("region_%d_%d.json.gz",
				regionData.regionX, regionData.regionY));

		try (OutputStream fos = Files.newOutputStream(regionFile);
			 GZIPOutputStream gzos = new GZIPOutputStream(fos);
			 Writer writer = new OutputStreamWriter(gzos)) {
			gson.toJson(regionData, writer);
		}

		log.info("Saved region data to {}", regionFile);
	}

	private void loadRecordedRegionsMetadata() {
		Path metadataFile = dataDirectory.resolve("metadata").resolve("regions_metadata.json");
		if (Files.exists(metadataFile)) {
			try (Reader reader = Files.newBufferedReader(metadataFile)) {
				RegionMetadata[] regions = gson.fromJson(reader, RegionMetadata[].class);
				if (regions != null) {
					for (RegionMetadata metadata : regions) {
						recordedRegions.put(metadata.regionId, metadata);
					}
					log.info("Loaded {} previously recorded regions", recordedRegions.size());
				}
			} catch (IOException e) {
				log.error("Error loading recorded regions metadata", e);
			}
		}
	}

	private void saveMetadata() {
		Path metadataFile = dataDirectory.resolve("metadata").resolve("regions_metadata.json");
		try (Writer writer = Files.newBufferedWriter(metadataFile)) {
			gson.toJson(recordedRegions.values().toArray(new RegionMetadata[0]), writer);
		} catch (IOException e) {
			log.error("Error saving metadata", e);
		}
	}

	@Provides
	WorldMapperConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(WorldMapperConfig.class);
	}
}