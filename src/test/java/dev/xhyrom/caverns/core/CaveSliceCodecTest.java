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
import static org.junit.jupiter.api.Assertions.assertSame;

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

	@Test
	void matchNearIncludesCavesSlightlyBelowAndAbove() {
		ChunkSliceProfile profile = sampleProfile();

		ChunkSliceProfile.SpanMatch below = profile.matchNear(0, 0, -20, 8);
		assertNotNull(below);
		assertEquals((short) -30, below.span().floorY());
		assertEquals(8, below.distance());
		assertNull(profile.matchNear(0, 0, -20, 7));

		ChunkSliceProfile.SpanMatch above = profile.matchNear(0, 0, -35, 8);
		assertNotNull(above);
		assertEquals((short) -30, above.span().floorY());
		assertEquals(6, above.distance());
		assertNull(profile.matchNear(0, 0, -35, 5));
	}

	@Test
	void matchNearRangeZeroIsExactSliceOnly() {
		ChunkSliceProfile profile = sampleProfile();

		ChunkSliceProfile.SpanMatch exact = profile.matchNear(0, 0, -29, 0);
		assertNotNull(exact);
		assertEquals(0, exact.distance());
		assertNull(profile.matchNear(0, 0, -27, 0));
		assertNull(profile.matchNear(0, 0, -20, 0));
	}

	@Test
	void matchNearPicksNearestSpanInWindow() {
		ChunkSliceProfile profile = sampleProfile();

		ChunkSliceProfile.SpanMatch nearest = profile.matchNear(0, 0, -40, 12);

		assertNotNull(nearest);
		assertEquals((short) -50, nearest.span().floorY());
		assertEquals(7, nearest.distance());
	}

	@Test
	void largestSpanPicksTheTallestOpenSpan() {
		ChunkSliceProfile profile = sampleProfile();

		ChunkSliceProfile.Span largest = profile.largestSpan(0, 0);
		assertNotNull(largest);
		assertEquals((short) -50, largest.floorY());
		assertEquals((short) -45, largest.ceilingY());
		assertNull(profile.largestSpan(1, 1));
	}

	@Test
	void matchNearIgnoresEmptyColumnsAndRespectsFluid() {
		ChunkSliceProfile profile = sampleProfile();

		assertNull(profile.matchNear(1, 1, -29, 8));
		ChunkSliceProfile.SpanMatch match = profile.matchNear(0, 0, -29, 8);
		assertNotNull(match);
		assertEquals(ChunkSliceProfile.FLUID_WATER, match.span().fluid());
	}
	@Test
	void emptyColumnsReuseSharedEmptyList() throws IOException {
		@SuppressWarnings("unchecked")
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		for (int i = 0; i < 256; i++) columns[i] = List.of();
		ChunkSliceProfile profile = new ChunkSliceProfile(new String[0], new String[0], columns);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		CaveSliceCodec.write(new DataOutputStream(bytes), profile);

		ChunkSliceProfile read = CaveSliceCodec.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));

		for (int i = 0; i < 256; i++) {
			assertEquals(List.of(), read.columns()[i]);
			assertSame(List.of(), read.columns()[i]);
		}
	}

}
