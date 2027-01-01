package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionDirtyTilesTest {
	@Test
	void marksTilesAndCoalescesHorizontalRuns() {
		RegionDirtyTiles tiles = new RegionDirtyTiles();
		assertTrue(tiles.isEmpty());

		tiles.mark(16, 32);
		tiles.mark(32, 32);
		tiles.mark(0, 0);

		assertFalse(tiles.isEmpty());
		List<RegionDirtyTiles.DirtyRun> runs = tiles.drain();
		assertEquals(2, runs.size());
		assertEquals(new RegionDirtyTiles.DirtyRun(0, 0, 16, 16), runs.get(0));
		assertEquals(new RegionDirtyTiles.DirtyRun(16, 32, 32, 16), runs.get(1));
		assertTrue(tiles.isEmpty());
	}

	@Test
	void snapsPixelsToTileAndDeduplicates() {
		RegionDirtyTiles tiles = new RegionDirtyTiles();
		tiles.mark(5, 7);
		tiles.mark(15, 15);
		tiles.mark(0, 0);

		List<RegionDirtyTiles.DirtyRun> runs = tiles.drain();
		assertEquals(1, runs.size());
		assertEquals(new RegionDirtyTiles.DirtyRun(0, 0, 16, 16), runs.get(0));
	}

	@Test
	void ignoresOutOfRangeCoordinates() {
		RegionDirtyTiles tiles = new RegionDirtyTiles();
		tiles.mark(-1, 0);
		tiles.mark(512, 0);
		tiles.mark(0, -16);
		tiles.mark(0, 512);

		assertTrue(tiles.isEmpty());
		assertTrue(tiles.drain().isEmpty());
	}

	@Test
	void drainClearsAndDoesNotDuplicate() {
		RegionDirtyTiles tiles = new RegionDirtyTiles();
		tiles.mark(0, 0);
		assertEquals(1, tiles.drain().size());
		assertTrue(tiles.drain().isEmpty());
	}
}
