package dev.xhyrom.caverns.core;

import java.util.List;
import java.util.Objects;

public final class ChunkSliceProfile {
	public static final byte FLUID_NONE = 0;
	public static final byte FLUID_WATER = 1;
	public static final byte FLUID_LAVA = 2;

	public record Span(short floorY, short ceilingY, short block, short biome, byte fluid) {
		public boolean containsFeet(int feetY) {
			return floorY < feetY && feetY <= ceilingY - 2;
		}
	}

	private final String[] blocks;
	private final String[] biomes;
	private final List<Span>[] columns;

	public ChunkSliceProfile(String[] blocks, String[] biomes, List<Span>[] columns) {
		this.blocks = Objects.requireNonNull(blocks, "blocks").clone();
		this.biomes = Objects.requireNonNull(biomes, "biomes").clone();
		if (columns.length != 256) {
			throw new IllegalArgumentException("Expected 256 columns, got " + columns.length);
		}
		@SuppressWarnings("unchecked")
		List<Span>[] copy = new List[256];
		System.arraycopy(columns, 0, copy, 0, 256);
		this.columns = copy;
	}

	public String[] blocks() {
		return blocks;
	}

	public String[] biomes() {
		return biomes;
	}

	public List<Span>[] columns() {
		return columns;
	}

	public List<Span> column(int x, int z) {
		return columns[x * 16 + z];
	}

	public Span spanAt(int x, int z, int feetY) {
		for (Span span : column(x, z)) {
			if (span.containsFeet(feetY)) {
				return span;
			}
		}
		return null;
	}

	public record SpanMatch(Span span, int distance) {
	}

	public Span largestSpan(int x, int z) {
		Span best = null;
		int bestHeight = -1;
		for (Span span : column(x, z)) {
			int height = span.ceilingY() - span.floorY() - 1;
			if (height > bestHeight) {
				best = span;
				bestHeight = height;
			}
		}
		return best;
	}

	/**
	 * Finds the closest cave span whose standable feet levels are within
	 * {@code range} blocks of {@code feetY}. Distance is measured from the
	 * player's feet to the nearest standable feet level in that span (0 when
	 * the player is inside it).
	 */
	public SpanMatch matchNear(int x, int z, int feetY, int range) {
		Span best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (Span span : column(x, z)) {
			int lowestFeet = span.floorY() + 1;
			int highestFeet = span.ceilingY() - 2;
			int distance;
			if (span.containsFeet(feetY)) {
				distance = 0;
			} else if (feetY < lowestFeet) {
				distance = lowestFeet - feetY;
			} else {
				distance = feetY - highestFeet;
			}
			if (distance <= range && distance < bestDistance) {
				best = span;
				bestDistance = distance;
			}
		}
		return best == null ? null : new SpanMatch(best, bestDistance);
	}
}
