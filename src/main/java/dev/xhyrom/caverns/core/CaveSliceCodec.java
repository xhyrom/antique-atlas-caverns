package dev.xhyrom.caverns.core;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CaveSliceCodec {
	private CaveSliceCodec() {
	}

	public static void write(DataOutput out, ChunkSliceProfile profile) throws IOException {
		writePalette(out, profile.blocks());
		writePalette(out, profile.biomes());
		for (int columnIndex = 0; columnIndex < 256; columnIndex++) {
			List<ChunkSliceProfile.Span> spans = profile.columns()[columnIndex];
			out.writeShort(spans.size());
			for (ChunkSliceProfile.Span span : spans) {
				out.writeShort(span.floorY());
				out.writeShort(span.ceilingY());
				out.writeShort(span.block());
				out.writeShort(span.biome());
				out.writeByte(span.fluid());
			}
		}
	}

	public static ChunkSliceProfile read(DataInput in) throws IOException {
		String[] blocks = readPalette(in);
		String[] biomes = readPalette(in);
		@SuppressWarnings("unchecked")
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		for (int columnIndex = 0; columnIndex < 256; columnIndex++) {
			int count = in.readUnsignedShort();
			if (count == 0) {
				columns[columnIndex] = List.of();
				continue;
			}
			List<ChunkSliceProfile.Span> spans = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				spans.add(new ChunkSliceProfile.Span(
					in.readShort(),
					in.readShort(),
					in.readShort(),
					in.readShort(),
					in.readByte()
				));
			}
			columns[columnIndex] = Collections.unmodifiableList(spans);
		}
		return new ChunkSliceProfile(blocks, biomes, columns);
	}

	private static void writePalette(DataOutput out, String[] palette) throws IOException {
		out.writeShort(palette.length);
		for (String value : palette) {
			out.writeUTF(value);
		}
	}

	private static String[] readPalette(DataInput in) throws IOException {
		int size = in.readUnsignedShort();
		String[] palette = new String[size];
		for (int i = 0; i < size; i++) {
			palette[i] = in.readUTF();
		}
		return palette;
	}
}
