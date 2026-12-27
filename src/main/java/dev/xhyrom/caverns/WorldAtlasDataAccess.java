package dev.xhyrom.caverns;

import folk.sisby.antique_atlas.TileTexture;
import net.minecraft.util.math.ChunkPos;

import java.util.Map;

public interface WorldAtlasDataAccess {
	Map<ChunkPos, TileTexture> caverns$getBiomeTiles();
}
