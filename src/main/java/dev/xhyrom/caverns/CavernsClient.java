package dev.xhyrom.caverns;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CavernsClient implements ClientModInitializer {
	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");

	@Override
	public void onInitializeClient() {
		CavernsConfig.INSTANCE.getClass();
		CavernsKeybindings.init();
		AtlasRenderer.registerOverlay(Caverns.id("cave_view"), new CaveOverlay());
		ClientTickEvents.END_CLIENT_TICK.register(CavernsAtlas::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CavernsAtlas.reset());
		LOGGER.info("[Antique Atlas: Caverns] Initialized cave view.");
	}
}
