package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.AtlasMode;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CurrentBinding;
import folk.sisby.antique_atlas.gui.AtlasOverlay;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.gui.BookmarkButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

public final class CaveOverlay implements AtlasOverlay {
	private static final Identifier SURFACE_ICON = Caverns.id("textures/gui/icons/surface.png");
	private static final Identifier PLAYER_Y_ICON = Caverns.id("textures/gui/icons/player_y.png");
	private static final Identifier ALL_ICON = Caverns.id("textures/gui/icons/all.png");
	private static final Identifier SHALLOW_ICON = Caverns.id("textures/gui/icons/shallow.png");
	private static final Identifier DEEP_ICON = Caverns.id("textures/gui/icons/deep.png");
	private static final Identifier CAVE_ICON = Caverns.id("textures/gui/icons/cave.png");
	private static final Text TITLE = Text.translatable("gui.antique_atlas_caverns.cave_view");
	private static final int BADGE_TEXT_COLOR = 0xFFFFD37A;
	private static final int BADGE_BACKGROUND = 0xB02B1A12;

	private final CurrentBinding<AtlasScreen, BookmarkButton> buttons = new CurrentBinding<>();

	private static Identifier iconFor(@Nullable CaveLayer layer) {
		if (layer == null) return SURFACE_ICON;
		if (layer.selector() instanceof CaveLayer.PlayerY) return PLAYER_Y_ICON;
		if (layer.selector() instanceof CaveLayer.AllDepths) return ALL_ICON;
		if (CaveLayers.SHALLOW.id().equals(layer.id())) return SHALLOW_ICON;
		if (CaveLayers.DEEP.id().equals(layer.id())) return DEEP_ICON;
		return CAVE_ICON;
	}

	@Override
	public void onScreenInit(AtlasScreen screen) {
		BookmarkButton button = new BookmarkButton(TITLE, iconFor(CavernsAtlas.currentLayer()), DyeColor.ORANGE.getEntityColor(), null, 12, 12, false, false);
		button.isClipped = !CavernsAtlas.isSupported(screen.dim());
		button.addListener(ignored -> {
			if (CavernsAtlas.toggle(screen.dim())) {
				MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0F));
			}
			CaveLayer layer = CavernsAtlas.currentLayer();
			button.setIconTexture(iconFor(layer));
			button.setSelected(CavernsAtlas.isEffective(screen.dim(), layer));
		});
		screen.addChild(button);
		screen.offsetSideButton(button);
		buttons.bind(screen, button);
	}

	@Override
	public void onScreenRender(AtlasScreenRenderContext context) {
		AtlasScreen screen = context.screen();
		boolean supported = CavernsAtlas.isSupported(screen.dim());
		CaveLayer layer = CavernsAtlas.currentLayer();
		boolean effective = CavernsAtlas.isEffective(screen.dim(), layer);
		boolean active = supported && layer != null;

		BookmarkButton button = buttons.get(screen);
		if (button != null) {
			button.isClipped = !supported;
			if (supported) {
				button.setSelected(active && effective);
				button.setIconTexture(iconFor(layer));
				button.setTitle(TITLE);
			}
		}

		if (!supported || !active || !effective) return;

		CaveMapRenderer.draw(screen, context.context());

		AtlasMode mode = CavernsAtlas.currentMode();
		Text label;
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			MinecraftClient client = MinecraftClient.getInstance();
			int playerY = client.player == null ? 0 : client.player.getBlockY();
			int range = Math.max(0, Math.min(24, CavernsConfig.INSTANCE.playerYRange));
			label = Text.translatable(mode.translationKey(), playerY, range);
		} else {
			label = Text.translatable(mode.translationKey());
		}

		TextRenderer textRenderer = MinecraftClient.getInstance().textRenderer;
		int x = AtlasRenderer.MAP_BORDER_WIDTH + 6;
		int y = AtlasRenderer.MAP_BORDER_HEIGHT + 6;
		int width = textRenderer.getWidth(label);
		int height = textRenderer.fontHeight;
		context.context().fill(x - 4, y - 3, x + width + 4, y + height + 3, BADGE_BACKGROUND);
		context.context().drawText(textRenderer, label, x, y, BADGE_TEXT_COLOR, true);
	}
}
