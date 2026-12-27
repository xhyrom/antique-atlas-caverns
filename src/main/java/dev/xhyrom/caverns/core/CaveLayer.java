package dev.xhyrom.caverns.core;

import java.util.Objects;

public record CaveLayer(String id, String translationKey, Selector selector) {
	public CaveLayer {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(translationKey, "translationKey");
		Objects.requireNonNull(selector, "selector");
	}

	public sealed interface Selector permits BelowSurface, Band, PlayerY, AllDepths {
	}

	public record BelowSurface() implements Selector {
	}

	public record PlayerY() implements Selector {
	}

	public record AllDepths() implements Selector {
	}

	public record Band(int minY, int maxY) implements Selector {
		public Band {
			if (minY > maxY) {
				throw new IllegalArgumentException("minY must not exceed maxY: " + minY + " > " + maxY);
			}
		}
	}
}
