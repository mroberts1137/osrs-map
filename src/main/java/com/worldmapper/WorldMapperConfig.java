package com.worldmapper;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("worldmapper")
public interface WorldMapperConfig extends Config {
	@ConfigItem(
			keyName = "scanInterval",
			name = "Scan Interval",
			description = "How often to scan for new regions (seconds)"
	)
	default int scanInterval() {
		return 5;
	}

	@ConfigItem(
			keyName = "recordObjects",
			name = "Record Objects",
			description = "Whether to record game objects (walls, decorations, etc.)"
	)
	default boolean recordObjects() {
		return true;
	}

	@ConfigItem(
			keyName = "enableRescanning",
			name = "Enable Rescanning",
			description = "Re-scan regions after a certain time to capture updates"
	)
	default boolean enableRescanning() {
		return false;
	}

	@ConfigItem(
			keyName = "rescanIntervalDays",
			name = "Rescan Interval (Days)",
			description = "Number of days before rescanning a region"
	)
	default int rescanIntervalDays() {
		return 30;
	}
}