package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveRoofRulesTest {
	@Test
	void roofPredicateRejectsAirLeavesFluidsReplaceableDestroyTranslucentBarrier() {
		assertTrue(CaveRoofRules.isRoof(false, false, false, false, false, false, false));
		assertFalse(CaveRoofRules.isRoof(true, false, false, false, false, false, false));
		assertFalse(CaveRoofRules.isRoof(false, true, false, false, false, false, false));
		assertFalse(CaveRoofRules.isRoof(false, false, true, false, false, false, false));
		assertFalse(CaveRoofRules.isRoof(false, false, false, true, false, false, false));
		assertFalse(CaveRoofRules.isRoof(false, false, false, false, true, false, false));
		assertFalse(CaveRoofRules.isRoof(false, false, false, false, false, true, false));
		assertFalse(CaveRoofRules.isRoof(false, false, false, false, false, false, true));
	}

	@Test
	void countsSlabsStairsAndWaterloggedSolidsAsRoof() {
		// Slabs, stairs and waterlogged stairs are not FluidBlock/liquid and are not translucent.
		assertTrue(CaveRoofRules.isRoof(false, false, false, false, false, false, false));
	}

	@Test
	void scanStartsAtFeetPlusOne() {
		assertEquals(65, CaveRoofRules.scanStartY(64));
		assertEquals(-29, CaveRoofRules.scanStartY(-30));
	}

	@Test
	void heightmapTopBlockIsHeightValueMinusOne() {
		assertEquals(69, CaveRoofRules.heightmapTopBlock(70));
		assertEquals(-64, CaveRoofRules.heightmapTopBlock(-63));
	}

	@Test
	void ceilingBoundsUseNonEmptySectionsAbovePlayerAndRejectNone() {
		CaveRoofRules.Bounds bounds = CaveRoofRules.ceilingScanBounds(10, -64, new int[]{2, 4, 6});
		assertNotNull(bounds);
		assertEquals(10, bounds.bottomY());
		assertEquals(-64 + 6 * 16 + 15, bounds.topY());

		CaveRoofRules.Bounds lower = CaveRoofRules.ceilingScanBounds(-63, -64, new int[]{1});
		assertNotNull(lower);
		assertEquals(-48, lower.bottomY());
		assertEquals(-33, lower.topY());

		assertNull(CaveRoofRules.ceilingScanBounds(10, -64, new int[]{2, 3}));
		assertNull(CaveRoofRules.ceilingScanBounds(10, -64, new int[0]));
	}
}
