package dev.xhyrom.caverns;

import net.minecraft.util.Identifier;

public final class Caverns {
	public static final String ID = "antique_atlas_caverns";

	private Caverns() {
	}

	public static Identifier id(String path) {
		return Identifier.of(ID, path);
	}
}
