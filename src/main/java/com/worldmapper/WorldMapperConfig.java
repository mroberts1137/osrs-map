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
			keyName = "recordNPCs",
			name = "Record NPCs",
			description = "Whether to record NPC positions"
	)
	default boolean recordNPCs() {
		return false;
	}
}