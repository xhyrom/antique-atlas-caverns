package dev.xhyrom.caverns;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.WorldSavePath;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CavernsClient implements ClientModInitializer {
	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");

	@Override
	public void onInitializeClient() {
		CavernsConfig.INSTANCE.getClass();
		CavernsKeybindings.init();
		CaveProfileScanner.init();
		AtlasRenderer.registerOverlay(Caverns.id("cave_view"), new CaveOverlay());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			CaveProfileScanner.tick(client);
			CavernsAtlas.tick(client);
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			CaveSliceStore.resetForJoin(computeWorldKey(client));
			CaveProfileScanner.reset();
			CavernsHud.reset();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			CaveSliceStore.flushAllAndWait(1000L);
			CaveSliceStore.clear();
			CaveProfileScanner.reset();
			CavernsAtlas.reset();
			CavernsHud.reset();
		});
		LOGGER.info("[Antique Atlas: Caverns] Initialized cave view.");
	}

	private static String computeWorldKey(MinecraftClient client) {
		if (client.getServer() != null) {
			try {
				String path = client.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().toString();
				return "sp_" + Integer.toHexString(path.hashCode());
			} catch (Exception e) {
				LOGGER.warn("[Antique Atlas: Caverns] Could not resolve singleplayer save path.", e);
				return "sp_unknown";
			}
		}
		if (client.getCurrentServerEntry() != null) {
			return "mp_" + Integer.toHexString(client.getCurrentServerEntry().address.hashCode());
		}
		return "unknown";
	}
}
