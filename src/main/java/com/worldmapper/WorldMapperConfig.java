package com.worldmapper;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup("worldmapper")
public interface WorldMapperConfig extends Config {

	@ConfigSection(
			name = "Recording",
			description = "Recording settings",
			position = 0
	)
	String recordingSection = "recording";

	@ConfigSection(
			name = "Overlay",
			description = "Overlay display settings",
			position = 1
	)
	String overlaySection = "overlay";

	@ConfigItem(
			keyName = "scanInterval",
			name = "Scan Interval",
			description = "How often to scan for new regions (ticks)",
			section = recordingSection
	)
	default int scanInterval() {
		return 5;
	}

	@ConfigItem(
			keyName = "recordObjects",
			name = "Record Objects",
			description = "Whether to record game objects (walls, decorations, etc.)",
			section = recordingSection
	)
	default boolean recordObjects() {
		return true;
	}

	@ConfigItem(
			keyName = "enableRescanning",
			name = "Enable Rescanning",
			description = "Re-scan regions after a certain time to capture updates",
			section = recordingSection
	)
	default boolean enableRescanning() {
		return false;
	}

	@ConfigItem(
			keyName = "rescanIntervalDays",
			name = "Rescan Interval (Days)",
			description = "Number of days before rescanning a region",
			section = recordingSection
	)
	default int rescanIntervalDays() {
		return 30;
	}

	// Overlay settings
	@ConfigItem(
			keyName = "showOverlay",
			name = "Show Overlay",
			description = "Display the location data overlay",
			section = overlaySection
	)
	default boolean showOverlay() {
		return true;
	}

	@ConfigItem(
			keyName = "showWorldCoordinates",
			name = "World Coordinates",
			description = "Show world X, Y, and plane",
			section = overlaySection
	)
	default boolean showWorldCoordinates() {
		return true;
	}

	@ConfigItem(
			keyName = "showSceneCoordinates",
			name = "Scene Coordinates",
			description = "Show scene/base coordinates",
			section = overlaySection
	)
	default boolean showSceneCoordinates() {
		return true;
	}

	@ConfigItem(
			keyName = "showRegionInfo",
			name = "Region Information",
			description = "Show region ID and coordinates",
			section = overlaySection
	)
	default boolean showRegionInfo() {
		return true;
	}

	@ConfigItem(
			keyName = "showChunkInfo",
			name = "Chunk Information",
			description = "Show chunk coordinates",
			section = overlaySection
	)
	default boolean showChunkInfo() {
		return false;
	}

	@ConfigItem(
			keyName = "showMapRegions",
			name = "Map Regions",
			description = "Show loaded map regions count",
			section = overlaySection
	)
	default boolean showMapRegions() {
		return true;
	}

	@ConfigItem(
			keyName = "showMapRegionsList",
			name = "Map Regions List",
			description = "Show list of loaded map region IDs",
			section = overlaySection
	)
	default boolean showMapRegionsList() {
		return false;
	}

	@ConfigItem(
			keyName = "showRecordingStatus",
			name = "Recording Status",
			description = "Show recording status and statistics",
			section = overlaySection
	)
	default boolean showRecordingStatus() {
		return true;
	}

	@ConfigItem(
			keyName = "showDebugInfo",
			name = "Debug Information",
			description = "Show debug information for region loading",
			section = overlaySection
	)
	default boolean showDebugInfo() {
		return true;
	}
}