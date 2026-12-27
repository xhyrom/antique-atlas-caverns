package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CaveSliceCodecTest {
	private static ChunkSliceProfile sampleProfile() {
		List<ChunkSliceProfile.Span>[] columns = emptyColumns();
		columns[0] = List.of(
			new ChunkSliceProfile.Span((short) -30, (short) -26, (short) 1, (short) 0, ChunkSliceProfile.FLUID_WATER),
			new ChunkSliceProfile.Span((short) -50, (short) -45, (short) 0, (short) 1, ChunkSliceProfile.FLUID_NONE)
		);
		columns[255] = List.of(new ChunkSliceProfile.Span((short) 10, (short) 16, (short) 0, (short) 0, ChunkSliceProfile.FLUID_LAVA));
		return new ChunkSliceProfile(
			new String[]{"minecraft:stone", "minecraft:deepslate"},
			new String[]{"minecraft:dripstone_caves", "minecraft:lush_caves"},
			columns
		);
	}

	@SuppressWarnings("unchecked")
	private static List<ChunkSliceProfile.Span>[] emptyColumns() {
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		for (int i = 0; i < columns.length; i++) columns[i] = List.of();
		return columns;
	}

	@Test
	void codecRoundTripsProfile() throws IOException {
		ChunkSliceProfile profile = sampleProfile();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		CaveSliceCodec.write(new DataOutputStream(bytes), profile);

		ChunkSliceProfile read = CaveSliceCodec.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));

		assertEquals(List.of(profile.blocks()), List.of(read.blocks()));
		assertEquals(List.of(profile.biomes()), List.of(read.biomes()));
		for (int i = 0; i < 256; i++) {
			assertEquals(profile.columns()[i], read.columns()[i], "column " + i);
		}
	}

	@Test
	void spanAtMatchesStandingFeetRules() {
		ChunkSliceProfile profile = sampleProfile();
		ChunkSliceProfile.Span span = profile.spanAt(0, 0, -29);

		assertNotNull(span);
		assertEquals((short) -30, span.floorY());
		assertEquals((short) -26, span.ceilingY());
		assertEquals(ChunkSliceProfile.FLUID_WATER, span.fluid());
		assertNotNull(profile.spanAt(0, 0, -28));
		assertNull(profile.spanAt(0, 0, -27));
		assertNull(profile.spanAt(0, 0, -30));
		assertNull(profile.spanAt(0, 0, 40));
		assertNull(profile.spanAt(1, 1, -29));
	}

	@Test
	void spanAtFindsSecondSpan() {
		ChunkSliceProfile profile = sampleProfile();

		ChunkSliceProfile.Span span = profile.spanAt(0, 0, -47);

		assertNotNull(span);
		assertEquals((short) -50, span.floorY());
		assertEquals((short) 1, span.biome());
	}

	@Test
	void columnIndexIsXTimes16PlusZ() {
		ChunkSliceProfile profile = sampleProfile();

		assertEquals((short) 0, profile.spanAt(15, 15, 12).block());
		assertEquals(ChunkSliceProfile.FLUID_LAVA, profile.spanAt(15, 15, 12).fluid());
	}
}
