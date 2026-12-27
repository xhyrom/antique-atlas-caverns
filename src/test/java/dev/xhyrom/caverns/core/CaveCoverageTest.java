package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveCoverageTest {
	@Test
	void constantsMatchSpec() {
		assertEquals(256, CaveCoverage.COLUMN_COUNT);
		assertEquals(32, CaveCoverage.MIN_CAVE_COLUMNS);
	}

	@Test
	void rejectsChunksBelowThreshold() {
		assertFalse(CaveCoverage.qualifies(0));
		assertFalse(CaveCoverage.qualifies(31));
	}

	@Test
	void acceptsChunksAtOrAboveThreshold() {
		assertTrue(CaveCoverage.qualifies(32));
		assertTrue(CaveCoverage.qualifies(256));
	}
}
