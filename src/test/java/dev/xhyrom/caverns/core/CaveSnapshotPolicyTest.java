package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveSnapshotPolicyTest {
	private static final long SETTLE = 150_000_000L;

	@Test
	void bucketCenterRoundsToFourBlockSlice() {
		assertEquals(2, CaveSnapshotPolicy.bucketCenter(0));
		assertEquals(6, CaveSnapshotPolicy.bucketCenter(4));
		assertEquals(-30, CaveSnapshotPolicy.bucketCenter(-31));
		assertEquals(-30, CaveSnapshotPolicy.bucketCenter(-29));
		assertEquals(-34, CaveSnapshotPolicy.bucketCenter(-33));
	}

	@Test
	void retargetsImmediatelyWithoutUsableActive() {
		assertTrue(CaveSnapshotPolicy.shouldRetarget(1_000L, 1_000L, SETTLE, false, 2, 6));
	}

	@Test
	void waitsForSettleWhenActiveUsable() {
		assertFalse(CaveSnapshotPolicy.shouldRetarget(1_000L, 1_000L, SETTLE, true, 2, 6));
		assertFalse(CaveSnapshotPolicy.shouldRetarget(1_000L + SETTLE - 1L, 1_000L, SETTLE, true, 2, 6));
		assertTrue(CaveSnapshotPolicy.shouldRetarget(1_000L + SETTLE, 1_000L, SETTLE, true, 2, 6));
		assertTrue(CaveSnapshotPolicy.shouldRetarget(1_000L, 1_000L, SETTLE, true, 6, 6));
	}

	@Test
	void bootstrapReadyRequiresAllExploredBaked() {
		assertTrue(CaveSnapshotPolicy.bootstrapReady(0, 0));
		assertTrue(CaveSnapshotPolicy.bootstrapReady(9, 9));
		assertTrue(CaveSnapshotPolicy.bootstrapReady(3, 5));
		assertFalse(CaveSnapshotPolicy.bootstrapReady(9, 8));
	}
}
