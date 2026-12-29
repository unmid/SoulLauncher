package dev.soulclient.pvp.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;

/** The few drawing calls the Soul UI is built on. */
public final class Gl {
	private Gl() {
	}

	static final int QUADS = GL11.GL_QUADS;
	static final int FAN = GL11.GL_TRIANGLE_FAN;
	static final int STRIP = GL11.GL_QUAD_STRIP;

	private static BufferBuilder buffer() {
		return Tesselator.getInstance().getBuffer();
	}

	private static void setup() {
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
		GlStateManager.disableAlphaTest();
		GlStateManager.disableCull();
	}

	private static void finish() {
		GlStateManager.enableCull();
		GlStateManager.enableAlphaTest();
		GlStateManager.color4f(1, 1, 1, 1);
	}

	static void begin(int mode) {
		setup();
		GlStateManager.disableTexture();
		GlStateManager.shadeModel(GL11.GL_SMOOTH);
		buffer().begin(mode, DefaultVertexFormat.POSITION_COLOR);
	}

	static void v(float x, float y, int c) {
		buffer().vertex(x, y, 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).nextVertex();
	}

	static void end() {
		Tesselator.getInstance().end();
		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.enableTexture();
		finish();
	}

	/** Quads with a picture on them, tinted by the color of each corner. */
	static void beginImage(int texture) {
		setup();
		GlStateManager.enableTexture();
		GlStateManager.color4f(1, 1, 1, 1);
		GlStateManager.bindTexture(texture);
		buffer().begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
	}

	static void v(float x, float y, float u, float v, int c) {
		buffer().vertex(x, y, 0).texture(u, v).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).nextVertex();
	}

	static void endImage() {
		Tesselator.getInstance().end();
		finish();
	}

	/** Window pixels, from the bottom left. */
	static void clip(int x, int y, int w, int h) {
		GL11.glEnable(GL11.GL_SCISSOR_TEST);
		GL11.glScissor(x, y, w, h);
	}

	static void unclip() {
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
	}

	public static int upload(BufferedImage img, boolean smooth) {
		return TextureUtil.upload(TextureUtil.genTextures(), img, smooth, true);
	}

	/** New pixels (ARGB) for a texture of the same size. */
	static void update(int texture, int w, int h, int[] pixels) {
		TextureUtil.uploadTexture(texture, pixels, w, h);
	}

	/** State for Minecraft's own text renderer. */
	public static void beginText() {
		setup();
		GlStateManager.enableTexture();
		GlStateManager.enableAlphaTest();
		GlStateManager.enableCull();
	}

	/** Minecraft's font, 9 units high at scale 1. */
	public static void text(String s, float x, float y, float scale, int color, boolean shadow) {
		beginText();
		GlStateManager.pushMatrix();
		GlStateManager.translatef(x, y, 0);
		GlStateManager.scalef(scale, scale, 1);
		Minecraft.getInstance().textRenderer.draw(s, 0, 0, color, shadow);
		GlStateManager.popMatrix();
		finish();
	}

	public static float textWidth(String s) {
		return Minecraft.getInstance().textRenderer.getWidth(s);
	}

	/** Flat drawing over everything, with this many GUI units per unit. */
	static void push(float scale) {
		GlStateManager.pushMatrix();
		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.disableDepthTest();
		GlStateManager.scalef(scale, scale, 1);
	}

	static void pop() {
		GlStateManager.enableDepthTest();
		GlStateManager.popMatrix();
		GlStateManager.color4f(1, 1, 1, 1);
	}
}
