package dev.xhyrom.caverns;

import folk.sisby.kaleido.api.WrappedConfig;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.Comment;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.IntegerRange;
import folk.sisby.kaleido.lib.quiltconfig.api.values.ValueList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;

import java.util.List;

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
	public int caveChunkTickLimit = 64;

	@Comment("How many blocks above and below the player's feet Y are included in the Caves at Y view.")
	@Comment("0 shows only the exact slice. Levels farther from the player are drawn in lighter ink.")
	@IntegerRange(min = 0, max = 24)
	public int playerYRange = 8;

	public boolean isSupported(RegistryKey<World> dimension) {
		return dimension != null && dimensions.contains(dimension.getValue().toString());
	}
}
