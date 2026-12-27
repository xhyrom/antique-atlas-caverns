package dev.xhyrom.caverns;

import folk.sisby.antique_atlas.TileTexture;

import java.util.Objects;

public record CaveTileResult(TileTexture tile, boolean noCaveTile) {
	public CaveTileResult {
		if (!noCaveTile && tile == null) {
			throw new IllegalArgumentException("A cave tile result must have a tile or be marked no-cave");
		}
	}

	public static CaveTileResult tile(TileTexture tile) {
		return new CaveTileResult(Objects.requireNonNull(tile, "tile"), false);
	}

	public static CaveTileResult noCave() {
		return new CaveTileResult(null, true);
	}
}
