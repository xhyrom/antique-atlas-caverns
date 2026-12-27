package dev.xhyrom.caverns;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public final class CavernsKeybindings {
	public static final String CATEGORY = "key.antique_atlas_caverns.category";
	private static KeyBinding toggleCave;

	private CavernsKeybindings() {
	}

	public static void init() {
		toggleCave = KeyBindingHelper.registerKeyBinding(new KeyBinding(
			"key.antique_atlas_caverns.toggle_cave",
			InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_C,
			CATEGORY
		));
	}

	public static boolean matches(int keyCode, int scanCode) {
		return toggleCave != null && toggleCave.matchesKey(keyCode, scanCode);
	}
}
