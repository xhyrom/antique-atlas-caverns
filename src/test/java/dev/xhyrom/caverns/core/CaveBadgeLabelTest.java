package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CaveBadgeLabelTest {
	@Test
	void usesPlayerYWhenDisplayedBucketMatches() {
		assertEquals(-31, CaveBadgeLabel.labelY(-31, -30, -30));
	}

	@Test
	void usesDisplayedYDuringStaleSlice() {
		assertEquals(-30, CaveBadgeLabel.labelY(-5, -30, -2));
	}

	@Test
	void fallsBackToPlayerYWhenNoSliceDisplayed() {
		assertEquals(12, CaveBadgeLabel.labelY(12, Integer.MIN_VALUE, 14));
	}
}
