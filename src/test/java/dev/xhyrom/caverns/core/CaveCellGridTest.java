package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveCellGridTest {
	@Test
	void packsAndUnpacksEveryCellField() {
		long cell = CaveCellGrid.cell(false, true, ChunkSliceProfile.FLUID_LAVA, 2, true, 7, -31);
		assertFalse(CaveCellGrid.isUnknown(cell));
		assertTrue(CaveCellGrid.isOpen(cell));
		assertEquals(ChunkSliceProfile.FLUID_LAVA, CaveCellGrid.fluid(cell));
		assertEquals(2, CaveCellGrid.biomeClass(cell));
		assertTrue(CaveCellGrid.deep(cell));
		assertEquals(7, CaveCellGrid.distance(cell));
		assertEquals(-31, CaveCellGrid.floorY(cell));

		long rock = CaveCellGrid.rockCell();
		assertFalse(CaveCellGrid.isUnknown(rock));
		assertFalse(CaveCellGrid.isOpen(rock));
		assertEquals(-64, CaveCellGrid.floorY(CaveCellGrid.cell(false, false, 0, 0, false, 0, -64)));

		long unknown = CaveCellGrid.unknownCell();
		assertTrue(CaveCellGrid.isUnknown(unknown));
		assertFalse(CaveCellGrid.isOpen(unknown));
	}

	@Test
	void distanceClampsToTwentyFour() {
		long cell = CaveCellGrid.cell(false, true, 0, 0, false, 99, 5);
		assertEquals(24, CaveCellGrid.distance(cell));
		assertEquals(0, CaveCellGrid.distance(CaveCellGrid.cell(false, true, 0, 0, false, -3, 5)));
	}

	@Test
	void nearSolidMatchesNaiveDilationForRandomGrids() {
		Random random = new Random(12345L);
		CaveCellGrid grid = new CaveCellGrid();
		boolean[] solid = new boolean[20 * 20];
		for (int gz = 0; gz < 20; gz++) {
			for (int gx = 0; gx < 20; gx++) {
				int pick = random.nextInt(4);
				long cell;
				if (pick == 0) {
					cell = CaveCellGrid.unknownCell();
					solid[gz * 20 + gx] = false;
				} else if (pick == 1) {
					cell = CaveCellGrid.cell(false, true, 0, 0, false, 0, 0);
					solid[gz * 20 + gx] = false;
				} else {
					cell = CaveCellGrid.rockCell();
					solid[gz * 20 + gx] = true;
				}
				grid.set(gx, gz, cell);
			}
		}
		grid.computeNearSolid(2);

		for (int gz = 0; gz < 20; gz++) {
			for (int gx = 0; gx < 20; gx++) {
				boolean expected = false;
				for (int dz = -2; dz <= 2 && !expected; dz++) {
					for (int dx = -2; dx <= 2; dx++) {
						if (dx == 0 && dz == 0) continue;
						int x = gx + dx;
						int z = gz + dz;
						if (x < 0 || z < 0 || x >= 20 || z >= 20) continue;
						if (solid[z * 20 + x]) {
							expected = true;
							break;
						}
					}
				}
				assertEquals(expected, grid.nearSolid(gx, gz), "cell " + gx + "," + gz);
			}
		}
	}
}
