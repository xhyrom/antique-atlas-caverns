package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveTickPolicyTest {
	@Test
	void closedAtlasAlwaysSkips() {
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(false, true, true, true, false));
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(false, true, true, true, true));
	}

	@Test
	void inactiveOrUnsupportedOrNoTerrainSkips() {
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(true, false, true, true, false));
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(true, true, false, true, false));
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(true, true, true, false, false));
	}

	@Test
	void openAtlasActiveSupportedTerrainUnensuredInitializesThenTicks() {
		assertEquals(CaveTickPolicy.Action.INITIALIZE_AND_TICK, CaveTickPolicy.plan(true, true, true, true, false));
	}

	@Test
	void ensuredLayerOnlyTicks() {
		assertEquals(CaveTickPolicy.Action.TICK, CaveTickPolicy.plan(true, true, true, true, true));
	}

	@Test
	void playerYBackgroundWorkNeedsVisibleConsumerAndSupportedDimension() {
		assertFalse(CaveTickPolicy.shouldMaintainPlayerY(false, false, true));
		assertFalse(CaveTickPolicy.shouldMaintainPlayerY(true, false, false));
		assertFalse(CaveTickPolicy.shouldMaintainPlayerY(false, true, false));
		assertTrue(CaveTickPolicy.shouldMaintainPlayerY(true, false, true));
		assertTrue(CaveTickPolicy.shouldMaintainPlayerY(false, true, true));
	}
}
