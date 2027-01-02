package dev.xhyrom.caverns.core;

public final class CaveSnapshotPolicy {
	private CaveSnapshotPolicy() {
	}

	public static int bucketCenter(int y) {
		return Math.floorDiv(y, 4) * 4 + 2;
	}

	public static boolean shouldRetarget(long nowNanos, long pendingSinceNanos, long settleNanos,
										 boolean activeUsable, int activeY, int desiredY) {
		if (desiredY == activeY) return true;
		if (!activeUsable) return true;
		if (activeY == Integer.MIN_VALUE) return true;
		return nowNanos - pendingSinceNanos >= Math.max(0L, settleNanos);
	}

	public static boolean bootstrapReady(int exploredInRing, int bakedInRing) {
		return bakedInRing >= exploredInRing;
	}
}
