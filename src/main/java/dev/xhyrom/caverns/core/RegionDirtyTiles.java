package dev.xhyrom.caverns.core;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

public final class RegionDirtyTiles {
	public static final int TILE_SIZE = 16;
	public static final int TILES_PER_SIDE = 32;

	public record DirtyRun(int x, int y, int width, int height) {
	}

	private final BitSet tiles = new BitSet(TILES_PER_SIDE * TILES_PER_SIDE);

	public void mark(int pixelX, int pixelY) {
		int tileX = Math.floorDiv(pixelX, TILE_SIZE);
		int tileY = Math.floorDiv(pixelY, TILE_SIZE);
		if (tileX < 0 || tileY < 0 || tileX >= TILES_PER_SIDE || tileY >= TILES_PER_SIDE) return;
		tiles.set(tileY * TILES_PER_SIDE + tileX);
	}

	public boolean isEmpty() {
		return tiles.isEmpty();
	}

	public List<DirtyRun> drain() {
		if (tiles.isEmpty()) return List.of();
		List<DirtyRun> runs = new ArrayList<>();
		for (int tileY = 0; tileY < TILES_PER_SIDE; tileY++) {
			int tileX = 0;
			while (tileX < TILES_PER_SIDE) {
				int index = tileY * TILES_PER_SIDE + tileX;
				if (!tiles.get(index)) {
					tileX++;
					continue;
				}
				int start = tileX;
				while (tileX < TILES_PER_SIDE && tiles.get(tileY * TILES_PER_SIDE + tileX)) {
					tiles.clear(tileY * TILES_PER_SIDE + tileX);
					tileX++;
				}
				runs.add(new DirtyRun(start * TILE_SIZE, tileY * TILE_SIZE, (tileX - start) * TILE_SIZE, TILE_SIZE));
			}
		}
		return runs;
	}
}
