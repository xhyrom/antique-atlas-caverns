package dev.xhyrom.caverns.fabric;

import dev.xhyrom.caverns.CavernsClient;
import net.fabricmc.api.ClientModInitializer;

public final class CavernsFabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CavernsClient.onInitializeClient();
	}
}
