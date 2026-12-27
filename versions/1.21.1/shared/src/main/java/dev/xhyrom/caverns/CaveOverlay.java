package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CurrentBinding;
import folk.sisby.antique_atlas.gui.AtlasOverlay;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.gui.BookmarkButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;

public final class CaveOverlay implements AtlasOverlay {
	private static final Identifier ICON = Caverns.id("textures/gui/icons/cave.png");
	private static final Text TITLE = Text.translatable("gui.antique_atlas_caverns.cave_view");
	private static final Text UNAVAILABLE = Text.translatable("gui.antique_atlas_caverns.cave_view_unavailable");
	private static final Text BADGE = Text.translatable("gui.antique_atlas_caverns.mode.caves");
	private static final int BADGE_COLOR = 0xFFFFD37A;

	private final CurrentBinding<AtlasScreen, BookmarkButton> buttons = new CurrentBinding<>();

	@Override
	public void onScreenInit(AtlasScreen screen) {
		BookmarkButton button = new BookmarkButton(TITLE, ICON, DyeColor.ORANGE.getEntityColor(), null, 12, 12, false, false);
		button.addListener(ignored -> {
			if (CavernsAtlas.toggle(screen.dim())) {
				MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0F));
			}
			button.setSelected(CavernsAtlas.isCaveViewActive() && CavernsAtlas.isSupported(screen.dim()));
		});
		screen.addChild(button);
		screen.offsetSideButton(button);
		buttons.bind(screen, button);
	}

	@Override
	public void onScreenRender(AtlasScreenRenderContext context) {
		AtlasScreen screen = context.screen();
		boolean supported = CavernsAtlas.isSupported(screen.dim());
		boolean active = supported && CavernsAtlas.isCaveViewActive();

		BookmarkButton button = buttons.get(screen);
		if (button != null) {
			button.setSelected(active);
			button.setTitle(supported ? TITLE : UNAVAILABLE);
		}

		if (active) {
			context.context().drawText(
				MinecraftClient.getInstance().textRenderer,
				BADGE,
				AtlasRenderer.MAP_BORDER_WIDTH + 4,
				AtlasRenderer.MAP_BORDER_HEIGHT + 4,
				BADGE_COLOR,
				true
			);
		}
	}
}
