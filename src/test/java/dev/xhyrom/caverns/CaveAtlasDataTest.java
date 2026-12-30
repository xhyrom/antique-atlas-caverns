package dev.xhyrom.caverns;

import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveAtlasDataTest {
	private static final RegistryKey<World> OVERWORLD = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("caverns_test", "overworld"));

	@Test
	void ensurePlayerYAreaQueuesOnlyExploredChunksNearCenterAndBakeable() {
		CaveAtlasData data = new CaveAtlasData();
		data.touchDimension(OVERWORLD);
		List<ChunkPos> explored = new ArrayList<>();
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				explored.add(new ChunkPos(x, z));
			}
		}
		// an explored chunk outside the area
		explored.add(new ChunkPos(20, 20));
		data.addExplored(explored);

		List<ChunkPos> bakeable = List.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(-1, 0));
		data.ensurePlayerYArea(null, 32, new ChunkPos(0, 0), 1, bakeable::contains);

		assertTrue(data.isPlayerYEnsured(32));
		assertTrue(data.isLoadingPlayerY(32));
		assertEquals(3, data.pendingPlayerY(32));
		assertFalse(data.pendingContainsPlayerY(32, new ChunkPos(2, 2)));
		assertFalse(data.pendingContainsPlayerY(32, new ChunkPos(20, 20)));
	}

	@Test
	void ensurePlayerYAreaDoesNotRequeueBakedChunks() {
		CaveAtlasData data = new CaveAtlasData();
		data.touchDimension(OVERWORLD);
		data.addExplored(List.of(new ChunkPos(0, 0), new ChunkPos(1, 0)));

		data.ensurePlayerYArea(null, 10, new ChunkPos(0, 0), 1, pos -> true);
		assertEquals(2, data.pendingPlayerY(10));

		// Simulate both chunks having been baked for this bucket.
		data.drainPlayerY(10);
		data.markPlayerYBaked(10, new ChunkPos(0, 0));
		data.markPlayerYBaked(10, new ChunkPos(1, 0));
		data.ensurePlayerYArea(null, 10, new ChunkPos(0, 0), 1, pos -> true);

		assertEquals(0, data.pendingPlayerY(10));
	}

	@Test
	void biomeTileCountGuardOnlySignalsWhenSizeChanges() {
		CaveAtlasData data = new CaveAtlasData();
		assertTrue(data.noteBiomeTileCount(0));
		assertFalse(data.noteBiomeTileCount(0));
		assertTrue(data.noteBiomeTileCount(5));
		assertFalse(data.noteBiomeTileCount(5));
	}
}
