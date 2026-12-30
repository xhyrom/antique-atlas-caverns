package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefreshGateTest {
	@Test
	void firstCheckAlwaysRunsThenWaitsForInterval() {
		assertTrue(RefreshGate.shouldRecheck(1_000_000_000L, 0L, 150_000_000L));
		assertFalse(RefreshGate.shouldRecheck(1_050_000_000L, 1_000_000_000L, 150_000_000L));
		assertTrue(RefreshGate.shouldRecheck(1_150_000_000L, 1_000_000_000L, 150_000_000L));
	}
}
