package dev.xhyrom.caverns.core;

public final class CaveCellGrid {
	public static final int SIZE = 20;
	public static final int MAX_DISTANCE = 24;
	private static final long UNKNOWN_BIT = 1L;
	private static final long OPEN_BIT = 1L << 1;

	private final long[] cells = new long[SIZE * SIZE];
	private final boolean[] nearSolid = new boolean[SIZE * SIZE];
	private final int[] prefix = new int[(SIZE + 1) * (SIZE + 1)];

	public static long cell(boolean unknown, boolean open, int fluid, int biomeClass, boolean deep, int distance, int floorY) {
		if (unknown) return unknownCell();
		long value = open ? OPEN_BIT : 0L;
		value |= (long) (fluid & 3) << 2;
		value |= (long) (biomeClass & 3) << 4;
		value |= (deep ? 1L : 0L) << 6;
		int clampedDistance = Math.max(0, Math.min(MAX_DISTANCE, distance));
		value |= (long) clampedDistance << 7;
		value |= ((long) floorY & 0xFFFFL) << 14;
		return value;
	}

	public static long unknownCell() {
		return UNKNOWN_BIT;
	}

	public static long rockCell() {
		return 0L;
	}

	public static boolean isUnknown(long cell) {
		return (cell & UNKNOWN_BIT) != 0L;
	}

	public static boolean isOpen(long cell) {
		return (cell & OPEN_BIT) != 0L;
	}

	public static int fluid(long cell) {
		return (int) ((cell >> 2) & 3L);
	}

	public static int biomeClass(long cell) {
		return (int) ((cell >> 4) & 3L);
	}

	public static boolean deep(long cell) {
		return ((cell >> 6) & 1L) != 0L;
	}

	public static int distance(long cell) {
		return (int) ((cell >> 7) & 0x3FL);
	}

	public static int floorY(long cell) {
		return (short) ((cell >> 14) & 0xFFFFL);
	}

	public void clear() {
		java.util.Arrays.fill(cells, 0L);
		java.util.Arrays.fill(nearSolid, false);
	}

	public void set(int gx, int gz, long cell) {
		cells[gz * SIZE + gx] = cell;
	}

	public long get(int gx, int gz) {
		return cells[gz * SIZE + gx];
	}

	public boolean isKnownSolid(int gx, int gz) {
		if (gx < 0 || gz < 0 || gx >= SIZE || gz >= SIZE) return false;
		long cell = cells[gz * SIZE + gx];
		return !isUnknown(cell) && !isOpen(cell);
	}

	public boolean nearSolid(int gx, int gz) {
		return nearSolid[gz * SIZE + gx];
	}

	public void computeNearSolid(int radius) {
		int r = Math.max(0, radius);
		int width = SIZE + 1;
		java.util.Arrays.fill(prefix, 0);
		for (int z = 0; z < SIZE; z++) {
			int row = 0;
			for (int x = 0; x < SIZE; x++) {
				int value = isKnownSolid(x, z) ? 1 : 0;
				row += value;
				prefix[(z + 1) * width + (x + 1)] = prefix[z * width + (x + 1)] + row;
			}
		}
		for (int z = 0; z < SIZE; z++) {
			for (int x = 0; x < SIZE; x++) {
				int x0 = Math.max(0, x - r);
				int x1 = Math.min(SIZE - 1, x + r);
				int z0 = Math.max(0, z - r);
				int z1 = Math.min(SIZE - 1, z + r);
				int sum = prefix[(z1 + 1) * width + (x1 + 1)]
					- prefix[z0 * width + (x1 + 1)]
					- prefix[(z1 + 1) * width + x0]
					+ prefix[z0 * width + x0];
				if (isKnownSolid(x, z)) sum--;
				nearSolid[z * SIZE + x] = sum > 0;
			}
		}
	}
}
