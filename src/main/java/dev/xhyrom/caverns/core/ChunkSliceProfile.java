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
}
