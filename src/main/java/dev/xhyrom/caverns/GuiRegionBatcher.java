package dev.xhyrom.caverns;

import com.mojang.blaze3d.systems.RenderSystem;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/**
 * Small immediate GUI batcher for full-texture region quads. Blend and shader
 * state are set once for the whole batch; a new buffer is only started when the
 * texture identifier changes.
 */
final class GuiRegionBatcher implements AutoCloseable {
	private final MatrixStack matrices;
	private Identifier currentTexture;
	private BufferBuilder buffer;

	GuiRegionBatcher(MatrixStack matrices) {
		this.matrices = matrices;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapProgram);
	}

	void drawRegion(Identifier texture, double x, double y, double size, int argb) {
		if (!texture.equals(currentTexture)) {
			flush();
			currentTexture = texture;
			RenderSystem.setShaderTexture(0, texture);
			buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT);
		}
		Matrix4f matrix = matrices.peek().getPositionMatrix();
		float x1 = (float) x;
		float y1 = (float) y;
		float x2 = (float) (x + size);
		float y2 = (float) (y + size);
		VertexConsumer consumer = buffer;
		consumer.vertex(matrix, x1, y1, 0.0F).color(argb).texture(0.0F, 0.0F).light(AtlasRenderer.MAX_LIGHT);
		consumer.vertex(matrix, x1, y2, 0.0F).color(argb).texture(0.0F, 1.0F).light(AtlasRenderer.MAX_LIGHT);
		consumer.vertex(matrix, x2, y2, 0.0F).color(argb).texture(1.0F, 1.0F).light(AtlasRenderer.MAX_LIGHT);
		consumer.vertex(matrix, x2, y1, 0.0F).color(argb).texture(1.0F, 0.0F).light(AtlasRenderer.MAX_LIGHT);
	}

	private void flush() {
		if (buffer == null) return;
		BuiltBuffer built = buffer.endNullable();
		if (built != null) BufferRenderer.drawWithGlobalProgram(built);
		buffer = null;
	}

	@Override
	public void close() {
		flush();
		RenderSystem.disableBlend();
	}
}
