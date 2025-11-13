package com.worldmapper;

import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

import javax.inject.Inject;
import java.awt.*;

public class WorldMapperOverlay extends Overlay {
    private final Client client;
    private final WorldMapperPlugin plugin;
    private final WorldMapperConfig config;
    private final PanelComponent panelComponent = new PanelComponent();

    @Inject
    private WorldMapperOverlay(Client client, WorldMapperPlugin plugin, WorldMapperConfig config) {
        this.client = client;
        this.plugin = plugin;
        this.config = config;
        setPosition(OverlayPosition.TOP_LEFT);
        setLayer(OverlayLayer.ABOVE_SCENE);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        if (!config.showOverlay()) {
            return null;
        }

        panelComponent.getChildren().clear();

        // Title
        panelComponent.getChildren().add(TitleComponent.builder()
                .text("World Mapper")
                .color(Color.CYAN)
                .build());

        Player localPlayer = client.getLocalPlayer();
        if (localPlayer == null) {
            panelComponent.getChildren().add(LineComponent.builder()
                    .left("Status:")
                    .right("No player data")
                    .build());
            return panelComponent.render(graphics);
        }

        WorldPoint playerLocation = localPlayer.getWorldLocation();
        Scene scene = client.getScene();

        // Basic world coordinates
        if (config.showWorldCoordinates()) {
            addSectionTitle("World Coordinates");
            addLine("World X:", String.valueOf(playerLocation.getX()));
            addLine("World Y:", String.valueOf(playerLocation.getY()));
            addLine("Plane:", String.valueOf(playerLocation.getPlane()));
        }

        // Scene/Base coordinates
        if (config.showSceneCoordinates()) {
            addSectionTitle("Scene Coordinates");
            addLine("Base X:", String.valueOf(client.getBaseX()));
            addLine("Base Y:", String.valueOf(client.getBaseY()));

            int sceneX = playerLocation.getX() - client.getBaseX();
            int sceneY = playerLocation.getY() - client.getBaseY();
            addLine("Scene X:", String.valueOf(sceneX));
            addLine("Scene Y:", String.valueOf(sceneY));
        }

        // Region information
        if (config.showRegionInfo()) {
            int regionX = playerLocation.getX() >> 6;
            int regionY = playerLocation.getY() >> 6;
            int regionId = (regionX << 8) | regionY;

            addSectionTitle("Region Information");
            addLine("Region ID:", String.valueOf(regionId));
            addLine("Region X:", String.valueOf(regionX));
            addLine("Region Y:", String.valueOf(regionY));

            int localX = playerLocation.getX() & 0x3F; // Mod 64
            int localY = playerLocation.getY() & 0x3F; // Mod 64
            addLine("Local X:", String.valueOf(localX));
            addLine("Local Y:", String.valueOf(localY));

            // Region base coordinates
            int regionBaseX = regionX << 6;
            int regionBaseY = regionY << 6;
            addLine("Region Base X:", String.valueOf(regionBaseX));
            addLine("Region Base Y:", String.valueOf(regionBaseY));

            // Check if region is recorded
            boolean isRecorded = plugin.isRegionRecorded(regionId);
            addLine("Recorded:", isRecorded ? "Yes" : "No",
                    isRecorded ? Color.GREEN : Color.YELLOW);

            if (isRecorded) {
                RegionMetadata metadata = plugin.getRegionMetadata(regionId);
                if (metadata != null) {
                    long daysAgo = (System.currentTimeMillis() - metadata.timestamp) / (1000L * 60 * 60 * 24);
                    addLine("Last Scan:", daysAgo + " days ago");
                    addLine("Tiles:", String.valueOf(metadata.tileCount));
                }
            }
        }

        // Chunk information
        if (config.showChunkInfo()) {
            int chunkX = playerLocation.getX() >> 3; // Divide by 8
            int chunkY = playerLocation.getY() >> 3; // Divide by 8

            addSectionTitle("Chunk Information");
            addLine("Chunk X:", String.valueOf(chunkX));
            addLine("Chunk Y:", String.valueOf(chunkY));

            int localChunkX = playerLocation.getX() & 0x7; // Mod 8
            int localChunkY = playerLocation.getY() & 0x7; // Mod 8
            addLine("Local Chunk X:", String.valueOf(localChunkX));
            addLine("Local Chunk Y:", String.valueOf(localChunkY));
        }

        // Map regions array
        if (config.showMapRegions()) {
            int[] mapRegions = client.getMapRegions();
            if (mapRegions != null) {
                addSectionTitle("Loaded Map Regions");
                addLine("Count:", String.valueOf(mapRegions.length));

                if (config.showMapRegionsList() && mapRegions.length > 0) {
                    StringBuilder regions = new StringBuilder();
                    for (int i = 0; i < Math.min(mapRegions.length, 100); i++) {
                        if (i > 0) regions.append(", ");
                        regions.append(mapRegions[i]);
                    }
                    if (mapRegions.length > 100) {
                        regions.append("...");
                    }
                    addLine("IDs:", regions.toString());
                }
            }
        }

        // Debug: Region loading check
        if (config.showDebugInfo() && scene != null) {
            int regionX = playerLocation.getX() >> 6;
            int regionY = playerLocation.getY() >> 6;
            int regionId = (regionX << 8) | regionY;
            int regionBaseX = regionX << 6;
            int regionBaseY = regionY << 6;
            int sceneBaseX = client.getBaseX();
            int sceneBaseY = client.getBaseY();

            addSectionTitle("Debug: Region Loading");

            int regionStartSceneX = regionBaseX - sceneBaseX;
            int regionStartSceneY = regionBaseY - sceneBaseY;

            addLine("Scene Offset X:", String.valueOf(regionStartSceneX));
            addLine("Scene Offset Y:", String.valueOf(regionStartSceneY));

            boolean withinBounds = regionStartSceneX >= 0 && regionStartSceneX + 64 <= 104 &&
                    regionStartSceneY >= 0 && regionStartSceneY + 64 <= 104;
            addLine("Within Scene:", withinBounds ? "Yes" : "No",
                    withinBounds ? Color.GREEN : Color.RED);

            // Scene boundaries
            addLine("Scene End X:", (regionStartSceneX + 64) + "/104");
            addLine("Scene End Y:", (regionStartSceneY + 64) + "/104");

            // Tile loading check
            Tile[][][] tiles = scene.getTiles();
            if (tiles != null && tiles[0] != null && withinBounds) {
                int sampleCount = 0;
                int loadedCount = 0;

                // Sample center tile of region
                int centerSceneX = regionStartSceneX + 32;
                int centerSceneY = regionStartSceneY + 32;

                if (centerSceneX >= 0 && centerSceneX < 104 && centerSceneY >= 0 && centerSceneY < 104) {
                    Tile centerTile = tiles[0][centerSceneX][centerSceneY];
                    boolean centerLoaded = centerTile != null &&
                            (centerTile.getSceneTilePaint() != null ||
                                    centerTile.getSceneTileModel() != null);
                    addLine("Center Tile:", centerLoaded ? "Loaded" : "Not Loaded",
                            centerLoaded ? Color.GREEN : Color.RED);
                }

                // Quick sample of corners
                for (int x : new int[]{0, 63}) {
                    for (int y : new int[]{0, 63}) {
                        int sceneX = regionStartSceneX + x;
                        int sceneY = regionStartSceneY + y;
                        if (sceneX >= 0 && sceneX < 104 && sceneY >= 0 && sceneY < 104) {
                            sampleCount++;
                            Tile tile = tiles[0][sceneX][sceneY];
                            if (tile != null && (tile.getSceneTilePaint() != null ||
                                    tile.getSceneTileModel() != null)) {
                                loadedCount++;
                            }
                        }
                    }
                }

                if (sampleCount > 0) {
                    addLine("Corner Samples:", loadedCount + "/" + sampleCount);
                }
            }
        }

        // Recording status
        if (config.showRecordingStatus()) {
            addSectionTitle("Recording Status");
            addLine("Recording:", plugin.isRecording() ? "Active" : "Inactive",
                    plugin.isRecording() ? Color.GREEN : Color.RED);
            addLine("Total Recorded:", String.valueOf(plugin.getRecordedRegionCount()));
            addLine("Scan Interval:", config.scanInterval() + " ticks");
        }

        return panelComponent.render(graphics);
    }

    private void addSectionTitle(String title) {
        panelComponent.getChildren().add(LineComponent.builder()
                .left("")
                .build());
        panelComponent.getChildren().add(LineComponent.builder()
                .left(title)
                .leftColor(Color.YELLOW)
                .build());
    }

    private void addLine(String left, String right) {
        addLine(left, right, Color.WHITE);
    }

    private void addLine(String left, String right, Color rightColor) {
        panelComponent.getChildren().add(LineComponent.builder()
                .left(left)
                .right(right)
                .rightColor(rightColor)
                .build());
    }
}