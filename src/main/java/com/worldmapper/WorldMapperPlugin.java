package com.worldmapper;

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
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
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import java.util.zip.GZIPInputStream;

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
	private ScheduledExecutorService executorService;

	@Inject
	private WorldMapperConfig config;

	private final Gson gson = new GsonBuilder().create();
	private final Map<Integer, RegionMetadata> recordedRegions = new HashMap<>();
	private Path dataDirectory;
	private boolean isRecording = false;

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
			// Start recording with a delay to ensure the scene is fully loaded
			executorService.schedule(this::recordCurrentScene, 3, TimeUnit.SECONDS);
		} else if (event.getGameState() != GameState.LOADING) {
			isRecording = false;
		}
	}

	private void recordCurrentScene() {
		if (!isRecording || client.getGameState() != GameState.LOGGED_IN) {
			return;
		}

		Scene scene = client.getScene();
		if (scene == null) {
			return;
		}

		Player localPlayer = client.getLocalPlayer();
		if (localPlayer == null) {
			return;
		}

		// Get the region the player is currently in
		WorldPoint playerLocation = localPlayer.getWorldLocation();
		int playerRegionId = getRegionId(playerLocation.getX(), playerLocation.getY());

		// Only record the region the player is actually standing in
		// This ensures the region is fully loaded
		if (shouldRecordRegion(playerRegionId)) {
			recordRegion(playerRegionId);
		}

		// Schedule next scan if still recording
		if (isRecording) {
			executorService.schedule(this::recordCurrentScene, config.scanInterval(), TimeUnit.SECONDS);
		}
	}

	/**
	 * Determines if a region should be recorded based on:
	 * 1. Whether it's been recorded before
	 * 2. If recorded, whether enough time has passed for a re-scan
	 * 3. Scene completeness check
	 */
	private boolean shouldRecordRegion(int regionId) {
		RegionMetadata metadata = recordedRegions.get(regionId);

		if (metadata == null) {
			// Never recorded before
			return isRegionFullyLoaded(regionId);
		}

		// Check if we should re-scan (for updates)
		if (config.enableRescanning()) {
			long daysSinceLastScan = (System.currentTimeMillis() - metadata.timestamp) / (1000 * 60 * 60 * 24);
			if (daysSinceLastScan >= config.rescanIntervalDays()) {
				return isRegionFullyLoaded(regionId);
			}
		}

		return false;
	}

	/**
	 * Checks if a region is fully loaded by verifying:
	 * 1. The region is in the center of the loaded scene
	 * 2. All tiles in the region have data
	 */
	private boolean isRegionFullyLoaded(int regionId) {
		Scene scene = client.getScene();
		if (scene == null) {
			return false;
		}

		Tile[][][] tiles = scene.getTiles();
		if (tiles == null) {
			return false;
		}

		int regionX = (regionId >> 8) & 0xFF;
		int regionY = regionId & 0xFF;
		int baseX = regionX * 64;
		int baseY = regionY * 64;

		// Check if this region is within the loaded scene bounds
		int sceneBaseX = client.getBaseX();
		int sceneBaseY = client.getBaseY();

		// The scene is 104x104, so we need the region to be well within bounds
		// A region is 64x64, so check if the entire region fits with margin
		if (baseX < sceneBaseX + 8 || baseX + 64 > sceneBaseX + 104 - 8 ||
				baseY < sceneBaseY + 8 || baseY + 64 > sceneBaseY + 104 - 8) {
			return false;
		}

		// Sample tiles throughout the region to verify loading
		int sampleCount = 0;
		int loadedCount = 0;

		for (int plane = 0; plane < 4; plane++) {
			if (tiles[plane] == null) continue;

			// Sample every 8th tile to check if region is loaded
			for (int x = 0; x < 64; x += 8) {
				for (int y = 0; y < 64; y += 8) {
					int sceneX = baseX - sceneBaseX + x;
					int sceneY = baseY - sceneBaseY + y;

					if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
						sampleCount++;
						Tile tile = tiles[plane][sceneX][sceneY];
						if (tile != null && (tile.getSceneTilePaint() != null || tile.getSceneTileModel() != null)) {
							loadedCount++;
						}
					}
				}
			}
		}

		// Consider the region fully loaded if at least 80% of sampled tiles are loaded
		return sampleCount > 0 && ((double) loadedCount / sampleCount) >= 0.8;
	}

	private int getRegionId(int worldX, int worldY) {
		int regionX = worldX / 64;
		int regionY = worldY / 64;
		return (regionX << 8) | regionY;
	}

	private void recordRegion(int regionId) {
		try {
			int regionX = (regionId >> 8) & 0xFF;
			int regionY = regionId & 0xFF;

			RegionData regionData = new RegionData();
			regionData.regionId = regionId;
			regionData.regionX = regionX;
			regionData.regionY = regionY;
			regionData.timestamp = System.currentTimeMillis();
			regionData.tiles = new ArrayList<>();

			Scene scene = client.getScene();
			Tile[][][] tiles = scene.getTiles();

			int baseX = regionX * 64;
			int baseY = regionY * 64;
			int sceneBaseX = client.getBaseX();
			int sceneBaseY = client.getBaseY();

			int tileCount = 0;

			// Iterate through all tiles in the region
			for (int plane = 0; plane < 4; plane++) {
				if (tiles[plane] == null) continue;

				for (int x = 0; x < 64; x++) {
					for (int y = 0; y < 64; y++) {
						int sceneX = baseX - sceneBaseX + x;
						int sceneY = baseY - sceneBaseY + y;

						if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
							Tile tile = tiles[plane][sceneX][sceneY];
							if (tile != null) {
								TileData tileData = extractTileData(tile, baseX + x, baseY + y, plane);
								if (tileData != null) {
									regionData.tiles.add(tileData);
									tileCount++;
								}
							}
						}
					}
				}
			}

			// Only save if we got a reasonable amount of data
			if (tileCount > 100) {  // Sanity check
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

				log.info("Recorded region {} ({}, {}) with {} tiles",
						regionId, regionX, regionY, tileCount);
			} else {
				log.warn("Region {} appears incomplete ({} tiles), skipping", regionId, tileCount);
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

		// Get tile height
		data.height = tile.getPlane();
		data.renderLevel = tile.getRenderLevel();

		// Get tile paint (ground texture/color)
		SceneTilePaint paint = tile.getSceneTilePaint();
		if (paint != null) {
			data.texture = paint.getTexture();
			data.rgb = paint.getRBG();
		}

		// Get tile model (for more complex ground shapes)
		SceneTileModel model = tile.getSceneTileModel();
		if (model != null) {
			data.hasModel = true;
			data.modelShape = model.getShape();
			data.modelRotation = model.getRotation();
		}

		// Record game objects
		GameObject[] gameObjects = tile.getGameObjects();
		if (gameObjects != null && config.recordObjects()) {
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

		// Record wall objects
		WallObject wall = tile.getWallObject();
		if (wall != null && config.recordObjects()) {
			data.wall = new ObjectData();
			data.wall.id = wall.getId();
			data.wall.orientation = wall.getOrientationA();
		}

		// Record decorative objects
		DecorativeObject decorative = tile.getDecorativeObject();
		if (decorative != null && config.recordObjects()) {
			data.decoration = new ObjectData();
			data.decoration.id = decorative.getId();
		}

		// Record ground objects
		GroundObject ground = tile.getGroundObject();
		if (ground != null && config.recordObjects()) {
			data.groundObject = new ObjectData();
			data.groundObject.id = ground.getId();
		}

		return data;
	}

	/**
	 * Saves region data with hierarchical directory structure:
	 * regions/XX/YY/region_XXXXYYYY.json.gz
	 */
	private void saveRegionData(RegionData regionData) throws IOException {
		// Create hierarchical directory: regions/regionX/regionY/
		Path regionXDir = dataDirectory.resolve("regions").resolve(String.valueOf(regionData.regionX));
		Files.createDirectories(regionXDir);

		Path regionFile = regionXDir.resolve(String.format("region_%d_%d.json.gz",
				regionData.regionX, regionData.regionY));

		// Save as compressed JSON
		try (OutputStream fos = Files.newOutputStream(regionFile);
			 GZIPOutputStream gzos = new GZIPOutputStream(fos);
			 Writer writer = new OutputStreamWriter(gzos)) {
			gson.toJson(regionData, writer);
		}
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