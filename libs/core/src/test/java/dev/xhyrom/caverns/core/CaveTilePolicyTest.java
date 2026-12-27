package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveTilePolicyTest {
	@Test
	void explicitCaveBiomeAlwaysUsesItsOwnProvider() {
		assertEquals(CaveTilePolicy.ProviderKind.EXPLICIT_CAVE_BIOME, CaveTilePolicy.providerFor(true, 64));
		assertEquals(CaveTilePolicy.ProviderKind.EXPLICIT_CAVE_BIOME, CaveTilePolicy.providerFor(true, 0));
		assertEquals(CaveTilePolicy.ProviderKind.EXPLICIT_CAVE_BIOME, CaveTilePolicy.providerFor(true, -63));
	}

	@Test
	void ordinaryFloorAboveZeroUsesStone() {
		assertEquals(CaveTilePolicy.ProviderKind.GENERIC_STONE, CaveTilePolicy.providerFor(false, 1));
		assertEquals(CaveTilePolicy.ProviderKind.GENERIC_STONE, CaveTilePolicy.providerFor(false, 48));
	}

	@Test
	void ordinaryFloorAtOrBelowZeroUsesDeepslate() {
		assertEquals(CaveTilePolicy.ProviderKind.GENERIC_DEEPSLATE, CaveTilePolicy.providerFor(false, 0));
		assertEquals(CaveTilePolicy.ProviderKind.GENERIC_DEEPSLATE, CaveTilePolicy.providerFor(false, -63));
	}

	@Test
	void deepslateFloorBoundaryIsZero() {
		assertFalse(CaveTilePolicy.isDeepslateFloor(1));
		assertTrue(CaveTilePolicy.isDeepslateFloor(0));
		assertTrue(CaveTilePolicy.isDeepslateFloor(-1));
	}
}
