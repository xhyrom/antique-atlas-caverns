package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CaveTickPolicyTest {
	@Test
	void inactiveOrUnsupportedOrNoTerrainSkips() {
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(false, true, true, false));
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(true, false, true, false));
		assertEquals(CaveTickPolicy.Action.SKIP, CaveTickPolicy.plan(true, true, false, false));
	}

	@Test
	void activeSupportedUninitializedDimensionInitializesThenTicks() {
		assertEquals(CaveTickPolicy.Action.INITIALIZE_AND_TICK, CaveTickPolicy.plan(true, true, true, false));
	}

	@Test
	void initializedDimensionOnlyTicks() {
		assertEquals(CaveTickPolicy.Action.TICK, CaveTickPolicy.plan(true, true, true, true));
	}
}
