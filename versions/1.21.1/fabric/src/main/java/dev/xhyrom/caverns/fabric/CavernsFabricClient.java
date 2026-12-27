package dev.xhyrom.caverns.fabric;

import net.fabricmc.api.ClientModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CavernsFabricClient implements ClientModInitializer {
	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");

	@Override
	public void onInitializeClient() {
		LOGGER.info("[Antique Atlas: Caverns] Initializing client.");
	}
}
