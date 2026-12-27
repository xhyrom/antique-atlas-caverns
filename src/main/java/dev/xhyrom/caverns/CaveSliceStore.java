package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveSliceCodec;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import folk.sisby.surveyor.util.RegionPos;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class CaveSliceStore {
	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");
	private static final int MAGIC = 0x43415631; // CAV1
	private static final int VERSION = 1;
	private static final int FLUSH_INTERVAL_TICKS = 600;

	private static final Map<RegionKey, RegionData> REGIONS = new HashMap<>();
	private static final Set<RegionKey> LOADED = new HashSet<>();
	private static final Set<RegionKey> DIRTY = new HashSet<>();
	private static String worldKey = "unknown";
	private static int ticks;

	private CaveSliceStore() {
	}

	private record RegionKey(RegistryKey<World> dimension, int x, int z) {
	}

	private static final class RegionData {
		final Map<Long, ChunkSliceProfile> chunks = new HashMap<>();
	}

	public static void resetForJoin(String key) {
		flushAll();
		worldKey = sanitize(key);
		REGIONS.clear();
		LOADED.clear();
		DIRTY.clear();
		ticks = 0;
	}

	public static ChunkSliceProfile getProfile(RegistryKey<World> dimension, ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		RegionKey key = new RegionKey(dimension, regionPos.x(), regionPos.z());
		ensureLoaded(key);
		RegionData data = REGIONS.get(key);
		return data == null ? null : data.chunks.get(pos.toLong());
	}

	public static void putProfile(RegistryKey<World> dimension, ChunkPos pos, ChunkSliceProfile profile) {
		RegionPos regionPos = RegionPos.of(pos);
		RegionKey key = new RegionKey(dimension, regionPos.x(), regionPos.z());
		ensureLoaded(key);
		REGIONS.computeIfAbsent(key, ignored -> new RegionData()).chunks.put(pos.toLong(), profile);
		DIRTY.add(key);
	}

	public static void tickFlush() {
		if (++ticks % FLUSH_INTERVAL_TICKS == 0) {
			flushDirty();
		}
	}

	public static void flushAll() {
		flushDirty();
	}

	public static void clear() {
		REGIONS.clear();
		LOADED.clear();
		DIRTY.clear();
	}

	private static void flushDirty() {
		for (RegionKey key : new ArrayList<>(DIRTY)) {
			saveRegion(key);
		}
		DIRTY.clear();
	}

	private static void ensureLoaded(RegionKey key) {
		if (!LOADED.add(key)) return;
		Path file = regionFile(key);
		if (!Files.isRegularFile(file)) return;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
			int magic = in.readInt();
			int version = in.readInt();
			if (magic != MAGIC || version != VERSION) {
				LOGGER.warn("[Antique Atlas: Caverns] Ignoring cave cache {} with unsupported header.", file);
				return;
			}
			int count = in.readInt();
			RegionData data = REGIONS.computeIfAbsent(key, ignored -> new RegionData());
			for (int i = 0; i < count; i++) {
				long chunkPos = in.readLong();
				data.chunks.put(chunkPos, CaveSliceCodec.read(in));
			}
		} catch (Exception e) {
			LOGGER.warn("[Antique Atlas: Caverns] Failed to read cave cache {}.", file, e);
		}
	}

	private static void saveRegion(RegionKey key) {
		RegionData data = REGIONS.get(key);
		if (data == null || data.chunks.isEmpty()) return;
		Path file = regionFile(key);
		try {
			Files.createDirectories(file.getParent());
			try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(
				file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
			))))) {
				out.writeInt(MAGIC);
				out.writeInt(VERSION);
				out.writeInt(data.chunks.size());
				for (Map.Entry<Long, ChunkSliceProfile> entry : data.chunks.entrySet()) {
					out.writeLong(entry.getKey());
					CaveSliceCodec.write(out, entry.getValue());
				}
			}
		} catch (IOException e) {
			LOGGER.warn("[Antique Atlas: Caverns] Failed to write cave cache {}.", file, e);
		}
	}

	private static Path regionFile(RegionKey key) {
		String dimension = sanitize(key.dimension().getValue().getNamespace() + "_" + key.dimension().getValue().getPath());
		return FabricLoader.getInstance().getGameDir()
			.resolve("data")
			.resolve("antique-atlas-caverns")
			.resolve(worldKey)
			.resolve(dimension)
			.resolve("r." + key.x() + "." + key.z() + ".bin");
	}

	private static String sanitize(String value) {
		StringBuilder out = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
				out.append(c);
			} else {
				out.append('_');
			}
		}
		return out.toString();
	}
}
