package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveDetectionStateTest {
	private static final long SECOND = 1_000_000_000L;
	private static final long MS = 1_000_000L;

	@Test
	void firstSampleCommitsImmediately() {
		CaveDetectionState state = new CaveDetectionState(SECOND);

		assertTrue(state.shouldSample(0L, 0, 64, 0));
		assertEquals(CaveSample.ACTIVE, state.update(0L, 0, 64, 0, CaveSample.ACTIVE));
		assertTrue(state.isCommittedCave());
		assertTrue(state.wantsCave());
		assertEquals(CaveSample.UNKNOWN, state.pending());
	}

	@Test
	void changeWaitsFullToggleDelay() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		state.update(0L, 0, 64, 0, CaveSample.ACTIVE);

		state.update(60L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		assertEquals(CaveSample.ACTIVE, state.committed());
		assertEquals(CaveSample.NOT_ACTIVE, state.pending());

		state.update(1059L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		assertEquals(CaveSample.ACTIVE, state.committed());

		state.update(1060L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		assertEquals(CaveSample.NOT_ACTIVE, state.committed());
		assertEquals(CaveSample.UNKNOWN, state.pending());
	}

	@Test
	void flickerShorterThanDelayDoesNotCommit() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		state.update(0L, 0, 64, 0, CaveSample.ACTIVE);
		state.update(100L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		state.update(500L * MS, 0, 64, 0, CaveSample.ACTIVE);

		assertEquals(CaveSample.ACTIVE, state.committed());
		assertEquals(CaveSample.UNKNOWN, state.pending());
	}

	@Test
	void unknownChangesNothing() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		assertEquals(CaveSample.UNKNOWN, state.update(0L, 0, 64, 0, CaveSample.UNKNOWN));
		assertEquals(CaveSample.UNKNOWN, state.committed());

		state.update(0L, 0, 64, 0, CaveSample.ACTIVE);
		state.update(100L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		assertEquals(CaveSample.ACTIVE, state.update(600L * MS, 0, 64, 0, CaveSample.UNKNOWN));
		assertEquals(CaveSample.NOT_ACTIVE, state.pending());
		assertEquals(CaveSample.ACTIVE, state.committed());
	}

	@Test
	void wantsCaveIsTrueWhileEnterPending() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		state.update(0L, 0, 64, 0, CaveSample.NOT_ACTIVE);
		state.update(100L * MS, 0, 64, 0, CaveSample.ACTIVE);

		assertFalse(state.isCommittedCave());
		assertTrue(state.wantsCave());
	}

	@Test
	void zeroDelayCommitsImmediately() {
		CaveDetectionState state = new CaveDetectionState(0L);
		state.update(0L, 0, 64, 0, CaveSample.NOT_ACTIVE);
		state.update(1L, 0, 64, 0, CaveSample.ACTIVE);

		assertEquals(CaveSample.ACTIVE, state.committed());
		assertEquals(CaveSample.UNKNOWN, state.pending());
	}

	@Test
	void resetClearsEverything() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		state.update(0L, 0, 64, 0, CaveSample.ACTIVE);
		state.update(100L * MS, 0, 64, 0, CaveSample.NOT_ACTIVE);
		state.reset();

		assertEquals(CaveSample.UNKNOWN, state.committed());
		assertEquals(CaveSample.UNKNOWN, state.pending());
		assertFalse(state.wantsCave());
		assertTrue(state.shouldSample(101L * MS, 0, 64, 0));
	}

	@Test
	void sampleGateHonorsMovementPendingAndStationaryIntervals() {
		CaveDetectionState state = new CaveDetectionState(SECOND);
		assertTrue(state.shouldSample(0L, 0, 64, 0));
		state.update(0L, 0, 64, 0, CaveSample.ACTIVE);

		assertFalse(state.shouldSample(49L * MS, 1, 64, 0));
		assertTrue(state.shouldSample(50L * MS, 1, 64, 0));
		state.update(50L * MS, 1, 64, 0, CaveSample.ACTIVE);
		assertTrue(state.shouldSample(100L * MS, 2, 64, 0));

		state.update(100L * MS, 2, 64, 0, CaveSample.NOT_ACTIVE);
		assertFalse(state.shouldSample(199L * MS, 2, 64, 0));
		assertTrue(state.shouldSample(200L * MS, 2, 64, 0));

		CaveDetectionState stationary = new CaveDetectionState(SECOND);
		stationary.update(0L, 0, 64, 0, CaveSample.ACTIVE);
		assertFalse(stationary.shouldSample(499L * MS, 0, 64, 0));
		assertTrue(stationary.shouldSample(500L * MS, 0, 64, 0));
	}
}
