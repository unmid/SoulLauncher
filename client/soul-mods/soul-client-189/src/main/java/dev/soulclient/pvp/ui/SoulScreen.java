package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.soul.Invites;
import dev.soulclient.pvp.soul.Toasts;

import java.util.ArrayList;
import java.util.List;

/**
 * Base of every Soul screen. Lays out on its own grid (the window is always
 * about 360 units tall and at least 540 wide), so the design looks the same at any GUI scale.
 */
public abstract class SoulScreen extends BaseScreen {
	protected final List<Btn> btns = new ArrayList<>();
	/** Layout size in this screen's own units. */
	protected float w;
	protected float h;
	protected float mx;
	protected float my;
	private long openedAt;
	private long lastFrame;
	/** Seconds since the previous frame, capped so a hitch doesn't skip animations. */
	protected float dt;

	/** A clickable element: glass, gradient or icon-only button. */
	protected class Btn {
		final String label;
		final Icons icon;
		final Runnable action;
		float x;
		float y;
		float w;
		float h;
		boolean enabled = true;
		/** Text only, no box: for the corners of the screen. */
		boolean bare;
		String tip;
		float hover;

		Btn(String label, Icons icon, float x, float y, float w, float h, Runnable action) {
			this.label = label;
			this.icon = icon;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.action = action;
		}

		Btn bare() {
			bare = true;
			return this;
		}

		Btn tip(String t) {
			tip = t;
			return this;
		}

		boolean over() {
			return enabled && mx >= x && mx < x + w && my >= y && my < y + h;
		}

		void render(float a) {
			hover = ease(hover, over() ? 1 : 0);
			float ta = enabled ? a : a * 0.35f;
			int fg = Draw.alpha(bare ? Draw.mix(0xFFC8C8C8, Theme.TEXT, hover) : Draw.mix(Theme.TEXT, Theme.INK, hover), ta);
			if (!bare) {
				// Hover turns the button gold with dark text; nothing else moves.
				Draw.round(x, y, w, h, 5, Draw.alpha(Draw.mix(Theme.GLASS, Theme.GOLD, hover), ta));
				Draw.ring(x, y, w, h, 5, 0.6f, Draw.alpha(0xFFFFFFFF, ta * 0.13f * (1 - hover)));
			}
			float cy = y + h / 2;
			if (label == null) {
				icon.draw(x + w / 2, cy, h * 0.5f, fg);
				return;
			}
			float size = Math.min(8.5f, h * 0.4f);
			float iw = icon == null ? 0 : size + 7;
			float tx = x + (w - Fonts.width(label, size, Fonts.MEDIUM) - iw) / 2;
			if (icon != null) {
				icon.draw(tx + size / 2, cy, size + 2.5f, bare ? fg : Draw.mix(Draw.alpha(Theme.GOLD, ta), fg, hover));
			}
			Fonts.left(label, tx + iw, cy, size, Fonts.MEDIUM, fg);
		}
	}

	protected Btn add(Btn b) {
		btns.add(b);
		return b;
	}

	/** Rebuild buttons for the current size. */
	protected abstract void layout();

	protected abstract void paint(float open);

	private float unit() {
		// Narrow windows get smaller units, so nothing is squeezed or cut off at the sides.
		return Math.max(1, Math.min(Math.round(Mc.height() / 360f * 2), (int) (Mc.width() / 540f * 2)) / 2f);
	}

	/** Lays everything out again. */
	@Override
	public void start() {
		if (openedAt == 0) {
			openedAt = System.nanoTime();
		}
		w = Mc.width() / unit();
		h = Mc.height() / unit();
		btns.clear();
		layout();
	}

	@Override
	final void frame() {
		long now = System.nanoTime();
		dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		float u = unit();
		mouse();
		Draw.scale(u);
		// The projection is in GUI units; this turns them into ours.
		Gl.push(u / Mc.guiScale());
		float t = Math.min(1, (now - openedAt) / 2.2e8f);
		paint(1 - (1 - t) * (1 - t) * (1 - t));
		Toasts.render(w);
		Invites.render(w, mx, my);
		Gl.pop();
	}

	private void mouse() {
		mx = Mc.mouseX() / unit();
		my = Mc.mouseY() / unit();
	}

	protected void tooltip(float a) {
		for (Btn b : btns) {
			if (b.tip != null && b.hover > 0.05f) {
				float tw = Fonts.width(b.tip, 7.5f, Fonts.MEDIUM) + 12;
				// Left dock tips open to the right, everything else below.
				boolean side = b.x < 60;
				float tx = side ? b.x + b.w + 6 : Math.max(4, Math.min(w - tw - 4, b.x + b.w / 2 - tw / 2));
				float ty = side ? b.y + b.h / 2 - 8 : b.y + b.h + 5;
				Draw.round(tx, ty, tw, 16, 3, Draw.alpha(0xF0000000, b.hover * a));
				Fonts.left(b.tip, tx + 6, ty + 8, 7.5f, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, b.hover * a));
			}
		}
	}

	protected float ease(float v, float to) {
		return v + (to - v) * Math.min(1, dt * 14);
	}

	@Override
	void pressed(int button) {
		mouse();
		if (button == 0 && Invites.click(mx, my)) {
			click();
			return;
		}
		if (button == 0) {
			for (Btn b : new ArrayList<>(btns)) {
				if (b.over()) {
					click();
					b.action.run();
					return;
				}
			}
		}
	}

	/** Left click where the mouse is. */
	public void press() {
		pressed(0);
	}

	protected static void click() {
		Mc.click();
	}

	@Override
	void typed(char chr, int key) {
		if (key == ESC) {
			Mc.open(null);
		}
	}
}
