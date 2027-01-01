package dev.xhyrom.caverns.core;

public final class CaveBadgeLabel {
	private CaveBadgeLabel() {
	}

	public static int labelY(int playerBlockY, int displayedSliceY, int desiredBucketY) {
		if (displayedSliceY == Integer.MIN_VALUE) return playerBlockY;
		return displayedSliceY == desiredBucketY ? playerBlockY : displayedSliceY;
	}
}
