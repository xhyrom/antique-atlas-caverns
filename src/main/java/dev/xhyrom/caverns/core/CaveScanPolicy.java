package dev.xhyrom.caverns.core;

/**
 * Pure decisions for the client chunk profile scanner.
 */
public final class CaveScanPolicy {
	public enum ScanDecision {
		SCAN,
		SKIP_CACHED,
		RETRY_LATER
	}

	private CaveScanPolicy() {
	}

	/**
	 * Highest exclusive Y that needs scanning for a column. Cave spans only
	 * qualify when their ceiling is below {@code surface - 2}, so everything at
	 * or above that height can be skipped without changing the profile.
	 */
	public static int columnLimitY(boolean hasSurfaceHeightmap, int surfaceY, int topY) {
		if (!hasSurfaceHeightmap) return topY;
		return Math.min(topY, surfaceY - 2);
	}

	public static boolean qualifiesCeiling(boolean hasSurfaceHeightmap, int ceilingY, int surfaceY) {
		return !hasSurfaceHeightmap || ceilingY < surfaceY - 2;
	}

	public static boolean shouldScan(boolean supportedDimension) {
		return supportedDimension;
	}

	public static ScanDecision decide(boolean force, boolean regionReady, boolean profilePresent) {
		if (force) return ScanDecision.SCAN;
		if (!regionReady) return ScanDecision.RETRY_LATER;
		return profilePresent ? ScanDecision.SKIP_CACHED : ScanDecision.SCAN;
	}
}
