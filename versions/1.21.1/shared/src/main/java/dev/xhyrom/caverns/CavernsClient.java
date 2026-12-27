package dev.xhyrom.caverns;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CavernsClient {
	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");

	private CavernsClient() {
	}

	public static void onInitializeClient() {
		CavernsConfig.INSTANCE.getClass();
		CavernsKeybindings.init();
		AtlasRenderer.registerOverlay(Caverns.id("cave_view"), new CaveOverlay());
		ClientTickEvents.END_WORLD_TICK.register(world -> CavernsAtlas.tick(MinecraftClient.getInstance()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CavernsAtlas.reset());
		LOGGER.info("[Antique Atlas: Caverns] Initialized cave view.");
	}
}
