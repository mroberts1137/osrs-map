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

	private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
	private final Set<Integer> recordedRegions = new HashSet<>();
	private Path dataDirectory;
	private boolean isRecording = false;

	@Override
	protected void startUp() throws Exception {
		// Create data directory
		dataDirectory = Paths.get(System.getProperty("user.home"), ".runelite", "world-mapper-data");
		Files.createDirectories(dataDirectory);

		// Load already recorded regions
		loadRecordedRegions();

		log.info("World Mapper started. Data directory: {}", dataDirectory);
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
			// Start recording with a delay to ensure the scene is loaded
			executorService.schedule(this::recordCurrentScene, 2, TimeUnit.SECONDS);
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

		WorldPoint playerLocation = localPlayer.getWorldLocation();

		// Get all regions currently loaded
		int[] mapRegions = client.getMapRegions();
		if (mapRegions == null) {
			return;
		}

		for (int regionId : mapRegions) {
			if (!recordedRegions.contains(regionId)) {
				recordRegion(regionId);
				recordedRegions.add(regionId);
				saveRecordedRegionsList();
			}
		}

		// Schedule next scan if still recording
		if (isRecording) {
			executorService.schedule(this::recordCurrentScene, config.scanInterval(), TimeUnit.SECONDS);
		}
	}

	private void recordRegion(int regionId) {
		try {
			RegionData regionData = new RegionData();
			regionData.regionId = regionId;
			regionData.regionX = regionId >> 8;
			regionData.regionY = regionId & 0xFF;
			regionData.timestamp = System.currentTimeMillis();
			regionData.tiles = new ArrayList<>();

			Scene scene = client.getScene();
			Tile[][][] tiles = scene.getTiles();

			// Calculate the base coordinates for this region
			int baseX = regionData.regionX * 64;
			int baseY = regionData.regionY * 64;

			// Iterate through all tiles in the region
			for (int plane = 0; plane < 4; plane++) {
				if (tiles[plane] == null) continue;

				for (int x = 0; x < 64; x++) {
					for (int y = 0; y < 64; y++) {
						// Convert to scene coordinates
						int sceneX = baseX - client.getBaseX() + x;
						int sceneY = baseY - client.getBaseY() + y;

						if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
							Tile tile = tiles[plane][sceneX][sceneY];
							if (tile != null) {
								TileData tileData = extractTileData(tile, baseX + x, baseY + y, plane);
								if (tileData != null) {
									regionData.tiles.add(tileData);
								}
							}
						}
					}
				}
			}

			// Save region data to file
			saveRegionData(regionData);
			log.info("Recorded region {} with {} tiles", regionId, regionData.tiles.size());

		} catch (Exception e) {
			log.error("Error recording region {}: ", regionId, e);
		}
	}

	private TileData extractTileData(Tile tile, int worldX, int worldY, int plane) {
		TileData data = new TileData();
		data.worldX = worldX;
		data.worldY = worldY;
		data.plane = plane;

		// Get tile height
		data.height = tile.getPlane();

		// Get render level (actual Z coordinate)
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
			data.modelFaceCount = model.getFaceX().length;
		}

		// Record game objects
		GameObject[] gameObjects = tile.getGameObjects();
		if (gameObjects != null) {
			data.gameObjects = new ArrayList<>();
			for (GameObject obj : gameObjects) {
				if (obj != null) {
					GameObjectData objData = new GameObjectData();
					objData.id = obj.getId();
					objData.x = obj.getWorldLocation().getX();
					objData.y = obj.getWorldLocation().getY();
					objData.plane = obj.getWorldLocation().getPlane();
					objData.orientation = obj.getOrientation();
					objData.type = obj.getRenderable().getClass().getSimpleName();
					data.gameObjects.add(objData);
				}
			}
		}

		// Record ground items
		ItemLayer itemLayer = tile.getItemLayer();
		if (itemLayer != null) {
			data.hasGroundItems = true;
		}

		// Record wall objects
		WallObject wall = tile.getWallObject();
		if (wall != null) {
			data.wallObject = new WallObjectData();
			data.wallObject.id = wall.getId();
			data.wallObject.orientation = wall.getOrientationA();
		}

		// Record decorative objects
		DecorativeObject decorative = tile.getDecorativeObject();
		if (decorative != null) {
			data.decorativeObject = new DecorativeObjectData();
			data.decorativeObject.id = decorative.getId();
		}

		// Record ground objects
		GroundObject ground = tile.getGroundObject();
		if (ground != null) {
			data.groundObject = new GroundObjectData();
			data.groundObject.id = ground.getId();
		}

		return data;
	}

	private void saveRegionData(RegionData regionData) throws IOException {
		Path regionFile = dataDirectory.resolve(String.format("region_%d.json", regionData.regionId));
		try (Writer writer = Files.newBufferedWriter(regionFile)) {
			gson.toJson(regionData, writer);
		}
	}

	private void loadRecordedRegions() {
		Path regionsListFile = dataDirectory.resolve("recorded_regions.json");
		if (Files.exists(regionsListFile)) {
			try (Reader reader = Files.newBufferedReader(regionsListFile)) {
				Integer[] regions = gson.fromJson(reader, Integer[].class);
				if (regions != null) {
					recordedRegions.addAll(Arrays.asList(regions));
					log.info("Loaded {} previously recorded regions", recordedRegions.size());
				}
			} catch (IOException e) {
				log.error("Error loading recorded regions list", e);
			}
		}
	}

	private void saveRecordedRegionsList() {
		Path regionsListFile = dataDirectory.resolve("recorded_regions.json");
		try (Writer writer = Files.newBufferedWriter(regionsListFile)) {
			gson.toJson(recordedRegions.toArray(new Integer[0]), writer);
		} catch (IOException e) {
			log.error("Error saving recorded regions list", e);
		}
	}

	@Provides
	WorldMapperConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(WorldMapperConfig.class);
	}
}