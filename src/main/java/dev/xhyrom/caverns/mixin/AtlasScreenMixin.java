package dev.xhyrom.caverns.mixin;

import dev.xhyrom.caverns.CavernsAtlas;
import dev.xhyrom.caverns.CavernsKeybindings;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AtlasScreen.class)
public abstract class AtlasScreenMixin {
	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void caverns$keyPressed(int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
		AtlasScreen self = (AtlasScreen) (Object) this;
		if (self.markerModal.getParent() == null && CavernsKeybindings.matches(keyCode, scanCode)) {
			if (CavernsAtlas.toggle(self.dim())) {
				MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0F));
			}
			cir.setReturnValue(true);
		}
	}
}
