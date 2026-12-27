package dev.xhyrom.caverns.core;

public final class CaveTilePolicy {
	public enum ProviderKind {
		EXPLICIT_CAVE_BIOME,
		GENERIC_STONE,
		GENERIC_DEEPSLATE
	}

	private CaveTilePolicy() {
	}

	public static ProviderKind providerFor(boolean explicitCaveBiome, int floorY) {
		if (explicitCaveBiome) {
			return ProviderKind.EXPLICIT_CAVE_BIOME;
		}
		return isDeepslateFloor(floorY) ? ProviderKind.GENERIC_DEEPSLATE : ProviderKind.GENERIC_STONE;
	}

	public static boolean isDeepslateFloor(int floorY) {
		return floorY <= 0;
	}
}
