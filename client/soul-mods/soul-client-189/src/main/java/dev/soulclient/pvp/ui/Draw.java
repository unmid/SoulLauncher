package dev.soulclient.pvp.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

/** Anti-aliased flat shapes: everything the Soul UI is made of. Coordinates are GUI units, colors ARGB. */
public final class Draw {
	private Draw() {
	}

	private static final int SEG = 6;
	private static final float[] COS = new float[SEG * 4 + 4];
	private static final float[] SIN = new float[SEG * 4 + 4];

	static {
		for (int i = 0; i < COS.length; i++) {
			// four corners of SEG+1 points each: 0..90, 90..180, ...
			double a = Math.PI / 2 * (i / (SEG + 1)) + Math.PI / 2 * (i % (SEG + 1)) / SEG;
			COS[i] = (float) Math.cos(a);
			SIN[i] = (float) Math.sin(a);
		}
	}

	static BufferBuilder buffer() {
		return Tesselator.getInstance().getBuffer();
	}

	private static float scale = 2;

	/** Physical pixels per unit for whatever is being drawn now (the HUD follows GUI scale, Soul screens use their own). */
	public static float scale() {
		return scale;
	}

	public static void scale(float s) {
		scale = s;
	}

	static void setup() {
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
		GlStateManager.disableAlphaTest();
		GlStateManager.disableCull();
	}

	/** State for Minecraft's own text renderer. */
	public static void beginText() {
		setup();
		GlStateManager.enableTexture();
		GlStateManager.enableAlphaTest();
		GlStateManager.enableCull();
	}

	static void finish() {
		GlStateManager.enableCull();
		GlStateManager.enableAlphaTest();
		GlStateManager.color4f(1, 1, 1, 1);
	}

	private static void begin(int mode) {
		setup();
		GlStateManager.disableTexture();
		GlStateManager.shadeModel(GL11.GL_SMOOTH);
		buffer().begin(mode, DefaultVertexFormat.POSITION_COLOR);
	}

	private static void end() {
		Tesselator.getInstance().end();
		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.enableTexture();
		finish();
	}

	private static void v(float x, float y, int c, float alpha) {
		buffer().vertex(x, y, 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, (int) ((c >>> 24) * alpha)).nextVertex();
	}

	public static void rect(float x, float y, float w, float h, int c) {
		gradient(x, y, w, h, c, c, false);
	}

	/** Two-color rectangle, left to right or top to bottom. */
	public static void gradient(float x, float y, float w, float h, int a, int b, boolean vertical) {
		if ((a >>> 24) == 0 && (b >>> 24) == 0) {
			return;
		}
		begin(GL11.GL_QUADS);
		v(x, y + h, vertical ? b : a, 1);
		v(x + w, y + h, b, 1);
		v(x + w, y, vertical ? a : b, 1);
		v(x, y, a, 1);
		end();
	}

	public static void round(float x, float y, float w, float h, float r, int c) {
		round(x, y, w, h, r, c, c);
	}

	/** Rounded rectangle with a left-to-right gradient and a one-pixel soft edge. */
	public static void round(float x, float y, float w, float h, float r, int left, int right) {
		if ((left >>> 24) == 0 && (right >>> 24) == 0 || w <= 0 || h <= 0) {
			return;
		}
		float px = 1f / scale;
		r = Math.max(px, Math.min(r, Math.min(w, h) / 2));
		int n = COS.length;
		begin(GL11.GL_TRIANGLE_FAN);
		v(x + w / 2, y + h / 2, mix(left, right, 0.5f), 1);
		for (int i = 0; i <= n; i++) {
			rim(x, y, w, h, r, i % n, 0, left, right, 1);
		}
		end();
		begin(GL11.GL_QUAD_STRIP);
		for (int i = 0; i <= n; i++) {
			rim(x, y, w, h, r, i % n, 0, left, right, 1);
			rim(x, y, w, h, r, i % n, px, left, right, 0);
		}
		end();
	}

	/** Outline of a rounded rectangle, {@code t} units thick. */
	public static void ring(float x, float y, float w, float h, float r, float t, int c) {
		if ((c >>> 24) == 0) {
			return;
		}
		float px = 0.75f / scale;
		r = Math.max(px, Math.min(r, Math.min(w, h) / 2));
		float[] off = {-t - px, -t, 0, px};
		float[] al = {0, 1, 1, 0};
		int n = COS.length;
		for (int k = 0; k < 3; k++) {
			begin(GL11.GL_QUAD_STRIP);
			for (int i = 0; i <= n; i++) {
				rim(x, y, w, h, r, i % n, off[k], c, c, al[k]);
				rim(x, y, w, h, r, i % n, off[k + 1], c, c, al[k + 1]);
			}
			end();
		}
	}

	/** Soft drop shadow around a rounded rectangle. */
	public static void shadow(float x, float y, float w, float h, float r, float spread, int alpha) {
		int n = COS.length;
		int c = alpha << 24;
		begin(GL11.GL_QUAD_STRIP);
		for (int i = 0; i <= n; i++) {
			rim(x, y, w, h, r, i % n, 0, c, c, 1);
			rim(x, y, w, h, r, i % n, spread, c, c, 0);
		}
		end();
	}

	public static void circle(float cx, float cy, float r, int c) {
		round(cx - r, cy - r, r * 2, r * 2, r, c);
	}

	private static void rim(float x, float y, float w, float h, float r, int i, float grow, int left, int right, float alpha) {
		int corner = i / (SEG + 1);
		float cx = corner == 0 || corner == 3 ? x + w - r : x + r;
		float cy = corner < 2 ? y + h - r : y + r;
		float rr = Math.max(0, r + grow);
		float px = cx + COS[i] * rr;
		float py = cy + SIN[i] * rr;
		v(px, py, left == right ? left : mix(left, right, (px - x) / w), alpha);
	}

	/** Textured quad; uv in 0..1. */
	public static void image(Identifier tex, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int c) {
		Minecraft.getInstance().getTextureManager().bind(tex);
		quad(x, y, w, h, u0, v0, u1, v1, c);
	}

	static void quad(float x, float y, float w, float h, float u0, float v0, float u1, float v1, int c) {
		setup();
		GlStateManager.enableTexture();
		GlStateManager.color4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
		BufferBuilder b = buffer();
		b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
		b.vertex(x, y + h, 0).texture(u0, v1).nextVertex();
		b.vertex(x + w, y + h, 0).texture(u1, v1).nextVertex();
		b.vertex(x + w, y, 0).texture(u1, v0).nextVertex();
		b.vertex(x, y, 0).texture(u0, v0).nextVertex();
		Tesselator.getInstance().end();
		finish();
	}

	/** Limits drawing to a rectangle given in GUI units (y down). */
	public static void clip(float x, float y, float w, float h) {
		float s = scale;
		GL11.glEnable(GL11.GL_SCISSOR_TEST);
		GL11.glScissor(Math.round(x * s), Math.round(Minecraft.getInstance().height - (y + h) * s),
				Math.max(0, Math.round(w * s)), Math.max(0, Math.round(h * s)));
	}

	public static void unclip() {
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
	}

	// ---- color helpers ---------------------------------------------------------

	public static int mix(int a, int b, float t) {
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		int out = 0;
		for (int s = 0; s < 32; s += 8) {
			int ca = a >>> s & 255;
			int cb = b >>> s & 255;
			out |= Math.round(ca + (cb - ca) * t) << s;
		}
		return out;
	}

	public static int alpha(int c, float a) {
		return c & 0xFFFFFF | Math.round((c >>> 24) * Math.max(0, Math.min(1, a))) << 24;
	}
}
