package dev.xhyrom.caverns.mixin;

import dev.xhyrom.caverns.CavernsAtlas;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.WorldAtlasData;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.util.RegionPos;
import net.minecraft.util.math.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;
import java.util.Map;

@Mixin(WorldAtlasData.class)
public abstract class WorldAtlasDataMixin {
	@Inject(
		method = "getTile(Lnet/minecraft/util/math/ChunkPos;)Lfolk/sisby/antique_atlas/TileTexture;",
		at = @At("HEAD"),
		cancellable = true
	)
	private void caverns$getTile(ChunkPos pos, CallbackInfoReturnable<TileTexture> cir) {
		WorldAtlasData self = (WorldAtlasData) (Object) this;
		if (CavernsAtlas.shouldOverride(self)) {
			cir.setReturnValue(CavernsAtlas.visibleTile(self, pos));
		}
	}

	@Inject(method = "onTerrainUpdated", at = @At("TAIL"))
	private void caverns$onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks, CallbackInfo ci) {
		CavernsAtlas.onTerrainUpdated((WorldAtlasData) (Object) this, summary, chunks);
	}

	@Inject(method = "isLoading", at = @At("RETURN"), cancellable = true)
	private void caverns$isLoading(CallbackInfoReturnable<Boolean> cir) {
		if (CavernsAtlas.isCaveLoading((WorldAtlasData) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
