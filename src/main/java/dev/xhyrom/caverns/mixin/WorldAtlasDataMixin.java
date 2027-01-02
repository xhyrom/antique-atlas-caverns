package dev.xhyrom.caverns.mixin;

import dev.xhyrom.caverns.CavernsAtlas;
import dev.xhyrom.caverns.WorldAtlasDataAccess;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.WorldAtlasData;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.util.RegionPos;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;
import java.util.Map;

@Mixin(WorldAtlasData.class)
public abstract class WorldAtlasDataMixin implements WorldAtlasDataAccess {
	@Accessor("biomeTiles")
	@Override
	public abstract Map<ChunkPos, TileTexture> caverns$getBiomeTiles();

	@Inject(
		method = "getTile(Lnet/minecraft/util/math/ChunkPos;)Lfolk/sisby/antique_atlas/TileTexture;",
		at = @At("HEAD"),
		cancellable = true
	)
	private void caverns$getTile(ChunkPos pos, CallbackInfoReturnable<TileTexture> cir) {
		WorldAtlasData self = (WorldAtlasData) (Object) this;
		if (CavernsAtlas.shouldOverride(self) && caverns$isAtlasRendering()) {
			cir.setReturnValue(CavernsAtlas.visibleTile(self, pos));
		}
	}

	/**
	 * Cave tiles replace surface tiles only for Antique Atlas' own map views
	 * (the open book or a hand-held atlas). Other readers, such as a minimap
	 * HUD, still get the real explored surface tiles when the book is left on a
	 * cave layer.
	 */
	private static boolean caverns$isAtlasRendering() {
		return MinecraftClient.getInstance().currentScreen instanceof AtlasScreen;
	}

	@Inject(method = "onTerrainUpdated", at = @At("TAIL"))
	private void caverns$onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks, CallbackInfo ci) {
		WorldAtlasData self = (WorldAtlasData) (Object) this;
		CavernsAtlas.queueTerrainUpdate(self, summary, chunks);
	}

	@Inject(method = "isLoading", at = @At("RETURN"), cancellable = true)
	private void caverns$isLoading(CallbackInfoReturnable<Boolean> cir) {
		if (CavernsAtlas.isCaveLoading((WorldAtlasData) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
