package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.SoulPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Crisp text at any size: each weight and pixel size gets its own glyph sheet,
 * rasterized at exactly the resolution it is shown at. Text with characters
 * outside the sheet (or with formatting codes) falls back to Minecraft's font.
 */
public final class Fonts {
	private Fonts() {
	}

	public static final int MEDIUM = 0;
	public static final int SEMI = 1;
	public static final int BOLD = 2;

	private static final String[] FILES = {"Poppins-Medium", "Poppins-SemiBold", "Poppins-Bold"};
	private static final Font[] BASE = new Font[3];
	private static final Map<Integer, Face> FACES = new HashMap<>();
	private static final String EXTRA = "\u00b7\u2019\u2026\u2014\u2013\u2022\u2192\u00d7";
	private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

	private static final class Face {
		final float[] adv = new float[256 + EXTRA.length()];
		final short[] u = new short[adv.length];
		final short[] v = new short[adv.length];
		final short[] w = new short[adv.length];
		final short[] h = new short[adv.length];
		final short[] ox = new short[adv.length];
		final short[] oy = new short[adv.length];
		int texture;
		int size;
		float cap;
	}

	private static int slot(char c) {
		return c < 256 ? c : EXTRA.indexOf(c) < 0 ? -1 : 256 + EXTRA.indexOf(c);
	}

	/** Null when the font can't be loaded; callers then use Minecraft's font. */
	private static Face face(int weight, float size) {
		int px = Math.max(6, Math.round(size * Draw.scale()));
		int key = px << 2 | weight;
		if (!FACES.containsKey(key)) {
			Face f = null;
			try {
				f = build(weight, px);
			} catch (Throwable t) {
				SoulPvp.LOG.warn("Soul font unavailable, using Minecraft's", t);
			}
			FACES.put(key, f);
		}
		return FACES.get(key);
	}

	private static Face build(int weight, int px) throws Exception {
		if (BASE[weight] == null) {
			try (InputStream in = Fonts.class.getResourceAsStream("/assets/soulclient/font/" + FILES[weight] + ".ttf")) {
				BASE[weight] = Font.createFont(Font.TRUETYPE_FONT, in);
			}
		}
		Font font = BASE[weight].deriveFont((float) px);
		Face f = new Face();
		f.cap = (float) font.createGlyphVector(FRC, "H").getVisualBounds().getHeight();
		GlyphVector[] glyphs = new GlyphVector[f.adv.length];
		// Huge sizes are only used for plain titles, so skip the accents there.
		int last = px > 48 ? 127 : f.adv.length;
		int area = 0;
		for (int i = 32; i < last; i++) {
			char c = i < 256 ? (char) i : EXTRA.charAt(i - 256);
			if (c > 126 && c < 160 || !font.canDisplay(c)) {
				continue;
			}
			glyphs[i] = font.createGlyphVector(FRC, new char[]{c});
			f.adv[i] = glyphs[i].getGlyphMetrics(0).getAdvanceX();
			Rectangle2D b = glyphs[i].getVisualBounds();
			f.ox[i] = (short) (Math.floor(b.getX()) - 1);
			f.oy[i] = (short) (Math.floor(b.getY()) - 1);
			f.w[i] = (short) (Math.ceil(b.getMaxX()) - f.ox[i] + 1);
			f.h[i] = (short) (Math.ceil(b.getMaxY()) - f.oy[i] + 1);
			area += (f.w[i] + 1) * (px * 3 / 2 + 1);
		}
		f.size = 128;
		while (f.size * f.size < area * 5 / 4) {
			f.size *= 2;
		}
		BufferedImage img = new BufferedImage(f.size, f.size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setColor(Color.WHITE);
		int x = 0;
		int y = 0;
		int row = 0;
		for (int i = 32; i < last; i++) {
			if (glyphs[i] == null) {
				continue;
			}
			if (x + f.w[i] + 1 > f.size) {
				x = 0;
				y += row + 1;
				row = 0;
			}
			f.u[i] = (short) x;
			f.v[i] = (short) y;
			g.translate(x - f.ox[i], y - f.oy[i]);
			g.fill(glyphs[i].getOutline());
			g.translate(f.ox[i] - x, f.oy[i] - y);
			x += f.w[i] + 1;
			row = Math.max(row, f.h[i]);
		}
		g.dispose();
		f.texture = upload(img);
		return f;
	}

	/** White-on-clear sheet as a GL texture (clear pixels stay white, so scaled edges don't darken). */
	static int upload(BufferedImage img) {
		int w = img.getWidth();
		int[] px = img.getRGB(0, 0, w, img.getHeight(), null, 0, w);
		for (int i = 0; i < px.length; i++) {
			if (px[i] >>> 24 == 0) {
				px[i] = 0xFFFFFF;
			}
		}
		img.setRGB(0, 0, w, img.getHeight(), px, 0, w);
		return TextureUtil.upload(TextureUtil.genTextures(), img, true, false);
	}

	private static boolean covered(Face f, String s) {
		if (f == null) {
			return false;
		}
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			int k = slot(c);
			if (c == '\u00a7' || k < 0 || f.adv[k] == 0) {
				return false;
			}
		}
		return true;
	}

	public static float width(String s, float size, int weight) {
		return width(s, size, weight, 0);
	}

	public static float width(String s, float size, int weight, float spacing) {
		Face f = face(weight, size);
		if (!covered(f, s)) {
			return Minecraft.getInstance().textRenderer.getWidth(s) * size / 9f;
		}
		float w = 0;
		for (int i = 0; i < s.length(); i++) {
			w += f.adv[slot(s.charAt(i))];
		}
		return w / Draw.scale() + spacing * Math.max(0, s.length() - 1);
	}

	/** Draws {@code s} from x, with its capitals vertically centered on cy. */
	public static void left(String s, float x, float cy, float size, int weight, int color) {
		draw(s, x, cy, size, weight, color, 0);
	}

	public static void center(String s, float cx, float cy, float size, int weight, int color) {
		draw(s, cx - width(s, size, weight) / 2, cy, size, weight, color, 0);
	}

	public static void right(String s, float x, float cy, float size, int weight, int color) {
		draw(s, x - width(s, size, weight), cy, size, weight, color, 0);
	}

	public static void spaced(String s, float cx, float cy, float size, int weight, int color, float spacing) {
		draw(s, cx - width(s, size, weight, spacing) / 2, cy, size, weight, color, spacing);
	}

	/** Shortens with an ellipsis to fit {@code max}. */
	public static String fit(String s, float max, float size, int weight) {
		if (width(s, size, weight) <= max) {
			return s;
		}
		int n = s.length();
		while (n > 0 && width(s.substring(0, n) + "\u2026", size, weight) > max) {
			n--;
		}
		return s.substring(0, n) + "\u2026";
	}

	private static void draw(String s, float x, float cy, float size, int weight, int color, float spacing) {
		if (color >>> 24 < 4 || s.isEmpty()) {
			return;
		}
		Face f = face(weight, size);
		if (!covered(f, s)) {
			vanilla(s, x, cy, size / 9f, color);
			return;
		}
		float k = 1f / Draw.scale();
		// Whole physical pixels: the sheet was made for exactly this grid.
		float penX = Math.round(x / k);
		float base = Math.round(cy / k + f.cap / 2);
		int r = color >> 16 & 255;
		int g = color >> 8 & 255;
		int b = color & 255;
		int a = color >>> 24;
		Draw.setup();
		GlStateManager.enableTexture();
		GlStateManager.color4f(1, 1, 1, 1);
		GlStateManager.bindTexture(f.texture);
		BufferBuilder buf = Draw.buffer();
		buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		double t = 1.0 / f.size;
		for (int i = 0; i < s.length(); i++) {
			int c = slot(s.charAt(i));
			if (f.w[c] > 2) {
				float x0 = (Math.round(penX) + f.ox[c]) * k;
				float y0 = (base + f.oy[c]) * k;
				float x1 = x0 + f.w[c] * k;
				float y1 = y0 + f.h[c] * k;
				double u0 = f.u[c] * t;
				double v0 = f.v[c] * t;
				double u1 = u0 + f.w[c] * t;
				double v1 = v0 + f.h[c] * t;
				buf.vertex(x0, y1, 0).texture(u0, v1).color(r, g, b, a).nextVertex();
				buf.vertex(x1, y1, 0).texture(u1, v1).color(r, g, b, a).nextVertex();
				buf.vertex(x1, y0, 0).texture(u1, v0).color(r, g, b, a).nextVertex();
				buf.vertex(x0, y0, 0).texture(u0, v0).color(r, g, b, a).nextVertex();
			}
			penX += f.adv[c] + spacing / k;
		}
		Tesselator.getInstance().end();
		Draw.finish();
	}

	private static void vanilla(String s, float x, float cy, float scale, int color) {
		TextRenderer tr = Minecraft.getInstance().textRenderer;
		Draw.setup();
		GlStateManager.enableTexture();
		GlStateManager.pushMatrix();
		GlStateManager.translatef(x, cy - 4 * scale, 0);
		GlStateManager.scalef(scale, scale, 1);
		tr.draw(s, 0, 0, color, false);
		GlStateManager.popMatrix();
		Draw.finish();
	}
}
