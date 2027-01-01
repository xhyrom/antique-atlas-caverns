package dev.xhyrom.caverns.core;

import org.jetbrains.annotations.Nullable;

public final class CaveRoofRules {
	private CaveRoofRules() {
	}

	public static boolean isRoof(boolean air, boolean leaves, boolean liquid, boolean replaceable,
								boolean pistonDestroys, boolean translucentBlock, boolean barrierLike) {
		return !air && !leaves && !liquid && !replaceable && !pistonDestroys && !translucentBlock && !barrierLike;
	}

	public static int scanStartY(int feetY) {
		return feetY + 1;
	}

	public static int heightmapTopBlock(int heightmapValue) {
		return heightmapValue - 1;
	}

	public record Bounds(int bottomY, int topY) {
	}

	public static @Nullable Bounds ceilingScanBounds(int startY, int bottomY, int[] nonEmptySectionIndexes) {
		int playerSection = Math.floorDiv(startY - bottomY, 16);
		int first = -1;
		int last = -1;
		for (int index : nonEmptySectionIndexes) {
			if (index < playerSection) continue;
			if (first < 0) first = index;
			last = index;
		}
		if (first < 0) return null;
		int bottom = Math.max(startY, bottomY + (first << 4));
		int top = bottomY + (last << 4) + 15;
		if (bottom > top) return null;
		return new Bounds(bottom, top);
	}
}
