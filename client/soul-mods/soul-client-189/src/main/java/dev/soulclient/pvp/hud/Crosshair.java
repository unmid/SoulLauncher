package dev.soulclient.pvp.hud;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.ui.Draw;

/** Crosshair shapes. */
public final class Crosshair {
	private Crosshair() {
	}

	private static final int[] COLORS = {0xFFFFFFFF, 0xFF55E0FF, 0xFF55FF7F, 0xFFFFE14D, 0xFFFF5CD6};

	public static void draw(int w, int h, boolean onTarget) {
		int c = onTarget ? 0xFFFF4D4D : COLORS[Cfg.CROSSHAIR_COLOR.index()];
		// Sizes are in physical pixels times half the GUI scale, so thin lines stay sharp.
		float px = Math.max(1, Math.round(Draw.scale() / 2)) / Draw.scale();
		float cx = Math.round(w * Draw.scale() / 2f) / Draw.scale();
		float cy = Math.round(h * Draw.scale() / 2f) / Draw.scale();
		float size = (float) Cfg.CROSSHAIR_SIZE.get() * px * 1.6f;
		float gap = (float) Cfg.CROSSHAIR_GAP.get() * px;
		switch (Cfg.CROSSHAIR.index()) {
			case 2:
				Draw.circle(cx, cy, Math.max(px, size * 0.3f), c);
				break;
			case 3:
				Draw.ring(cx - size, cy - size, size * 2, size * 2, size, px, c);
				Draw.circle(cx, cy, px, c);
				break;
			default:
				bar(cx - gap - size, cy - px / 2, size, px, c);
				bar(cx + gap, cy - px / 2, size, px, c);
				bar(cx - px / 2, cy + gap, px, size, c);
				if (Cfg.CROSSHAIR.index() != 4) {
					bar(cx - px / 2, cy - gap - size, px, size, c);
				}
		}
	}

	private static void bar(float x, float y, float w, float h, int c) {
		float o = 1 / Draw.scale();
		Draw.rect(x - o, y - o, w + 2 * o, h + 2 * o, 0x66000000);
		Draw.rect(x, y, w, h, c);
	}
}
