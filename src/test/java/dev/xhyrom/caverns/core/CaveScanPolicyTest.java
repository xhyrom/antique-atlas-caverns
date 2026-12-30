package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveScanPolicyTest {
	@Test
	void columnLimitStopsBelowSurfaceSoAboveGroundAirIsNotScanned() {
		assertEquals(68, CaveScanPolicy.columnLimitY(true, 70, 320));
		assertEquals(320, CaveScanPolicy.columnLimitY(true, 400, 320));
		assertEquals(320, CaveScanPolicy.columnLimitY(false, 70, 320));
		assertEquals(-64, CaveScanPolicy.columnLimitY(true, -62, 320));
	}

	@Test
	void spansQualifyOnlyBelowSurfaceMinusTwo() {
		assertTrue(CaveScanPolicy.qualifiesCeiling(true, 67, 70));
		assertFalse(CaveScanPolicy.qualifiesCeiling(true, 68, 70));
		assertTrue(CaveScanPolicy.qualifiesCeiling(false, 280, 320));
	}

	@Test
	void unsupportedDimensionsAreNotScanned() {
		assertFalse(CaveScanPolicy.shouldScan(false));
		assertTrue(CaveScanPolicy.shouldScan(true));
	}

	@Test
	void scanDecisionWaitsForRegionLoadBeforeCacheCheck() {
		assertEquals(CaveScanPolicy.ScanDecision.SCAN, CaveScanPolicy.decide(true, false, false));
		assertEquals(CaveScanPolicy.ScanDecision.RETRY_LATER, CaveScanPolicy.decide(false, false, false));
		assertEquals(CaveScanPolicy.ScanDecision.RETRY_LATER, CaveScanPolicy.decide(false, false, true));
		assertEquals(CaveScanPolicy.ScanDecision.SKIP_CACHED, CaveScanPolicy.decide(false, true, true));
		assertEquals(CaveScanPolicy.ScanDecision.SCAN, CaveScanPolicy.decide(false, true, false));
	}
}
