package dev.xhyrom.caverns.core;

/**
 * Bounding box of dirty pixels inside a region texture. Used to upload only
 * the changed sub-rectangle instead of the full 512x512 image.
 */
public final class DirtyRect {
	private int minX = Integer.MAX_VALUE;
	private int minY = Integer.MAX_VALUE;
	private int maxX = Integer.MIN_VALUE;
	private int maxY = Integer.MIN_VALUE;

	public void mark(int x, int y, int width, int height) {
		int x0 = Math.max(0, x);
		int y0 = Math.max(0, y);
		int x1 = Math.min(512, x + width);
		int y1 = Math.min(512, y + height);
		if (x0 >= x1 || y0 >= y1) return;
		if (x0 < minX) minX = x0;
		if (y0 < minY) minY = y0;
		if (x1 > maxX) maxX = x1;
		if (y1 > maxY) maxY = y1;
	}

	public boolean isEmpty() {
		return minX >= maxX || minY >= maxY;
	}

	public int minX() {
		return minX;
	}

	public int minY() {
		return minY;
	}

	public int maxX() {
		return maxX;
	}

	public int maxY() {
		return maxY;
	}

	public int width() {
		return maxX - minX;
	}

	public int height() {
		return maxY - minY;
	}
}
