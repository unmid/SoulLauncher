package dev.soulclient.pvp.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/**
 * Base of every Soul screen. Lays out on its own grid (the window is always
 * about 360 units tall), so the design looks the same at any GUI scale.
 */
public abstract class SoulScreen extends Screen {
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
				// Hover turns the button white with black text; nothing else moves.
				Draw.round(x, y, w, h, 3, Draw.alpha(Draw.mix(Theme.GLASS, 0xFFFFFFFF, hover), ta));
			}
			float cy = y + h / 2;
			if (label == null) {
				icon.draw(x + w / 2, cy, h * 0.5f, fg);
				return;
			}
			float size = Math.min(8.5f, h * 0.4f);
			float iw = icon == null ? 0 : size + 4;
			float tx = x + (w - Fonts.width(label, size, Fonts.MEDIUM) - iw) / 2;
			if (icon != null) {
				icon.draw(tx + size / 2, cy, size + 1.5f, fg);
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
		return Math.max(1, Math.round(minecraft.height / 360f * 2) / 2f);
	}

	@Override
	public void init() {
		if (openedAt == 0) {
			openedAt = System.nanoTime();
		}
		w = minecraft.width / unit();
		h = minecraft.height / unit();
		btns.clear();
		layout();
	}

	@Override
	public final void render(int mouseX, int mouseY, float tickDelta) {
		long now = System.nanoTime();
		dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		float u = unit();
		mouse();
		Draw.scale(u);
		float k = u / new Window(minecraft).getScale();
		GlStateManager.pushMatrix();
		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.disableDepthTest();
		// The projection is in GUI units; k turns them into ours.
		GlStateManager.scalef(k, k, 1);
		float t = Math.min(1, (now - openedAt) / 2.2e8f);
		paint(1 - (1 - t) * (1 - t) * (1 - t));
		GlStateManager.enableDepthTest();
		GlStateManager.popMatrix();
		GlStateManager.color4f(1, 1, 1, 1);
	}

	private void mouse() {
		mx = Mouse.getX() / unit();
		my = (minecraft.height - Mouse.getY() - 1) / unit();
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
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		mouse();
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

	protected static void click() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.of(new Identifier("gui.button.press"), 1.0F));
	}
}
