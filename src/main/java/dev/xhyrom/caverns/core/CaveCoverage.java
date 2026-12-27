package dev.xhyrom.caverns.core;

public final class CaveCoverage {
	public static final int COLUMN_COUNT = 256;
	public static final int MIN_CAVE_COLUMNS = 32;

	private CaveCoverage() {
	}

	public static boolean qualifies(int caveFloorColumns) {
		return caveFloorColumns >= MIN_CAVE_COLUMNS;
	}
}
