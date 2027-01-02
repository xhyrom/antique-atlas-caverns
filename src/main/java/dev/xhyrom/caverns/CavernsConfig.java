package dev.xhyrom.caverns;

import folk.sisby.kaleido.api.WrappedConfig;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.Comment;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.IntegerRange;
import folk.sisby.kaleido.lib.quiltconfig.api.values.ValueList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@SuppressWarnings("CanBeFinal")
public class CavernsConfig extends WrappedConfig {
	public static final CavernsConfig INSTANCE = WrappedConfig.createToml(
		FabricLoader.getInstance().getConfigDir(),
		"",
		"antique-atlas-caverns",
		CavernsConfig.class
	);

	@Comment("Dimensions where the cave view is available.")
	public List<String> dimensions = ValueList.create("", "minecraft:overworld");

	@Comment("Maximum number of cave chunks baked per client tick.")
	@IntegerRange(min = 1, max = 1000)
	public int caveChunkTickLimit = 16;

	@Comment("How many blocks above and below the player's feet Y are included in the Caves at Y view.")
	@Comment("0 shows only the exact slice. Levels farther from the player are drawn in lighter ink.")
	@IntegerRange(min = 0, max = 24)
	public int playerYRange = 8;

	@Comment("Radius of the solid roof square used to detect the cave HUD automatically.")
	@Comment("0 checks 1x1, 1 checks 3x3, 2 checks 5x5, matching Xaero's roof size option.")
	@IntegerRange(min = 0, max = 2)
	public int hudRoofRadius = 1;

	@Comment("Milliseconds the roof state must stay unchanged before the HUD switches between surface and caves.")
	@IntegerRange(min = 0, max = 5000)
	public int hudCaveToggleDelayMs = 1000;

	private List<String> cachedDimensions;
	private List<String> cachedValues = List.of();
	private Set<Identifier> cachedSupported = Set.of();

	private Set<Identifier> supportedDimensions() {
		List<String> current = dimensions == null ? List.of() : dimensions;
		if (current != cachedDimensions || !current.equals(cachedValues)) {
			cachedDimensions = current;
			cachedValues = List.copyOf(current);
			Set<Identifier> parsed = new HashSet<>();
			for (String value : current) {
				Identifier identifier = Identifier.tryParse(value);
				if (identifier != null) parsed.add(identifier);
			}
			cachedSupported = Set.copyOf(parsed);
		}
		return cachedSupported;
	}

	public boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return dimension != null && supportedDimensions().contains(dimension.getValue());
	}
}
