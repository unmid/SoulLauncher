package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.hypixel.Hypixel;
import net.minecraft.client.gui.screen.Screen;

/** One click into any popular Hypixel game. */
public final class QuickPlayScreen extends SoulScreen {
	private final Screen parent;

	public QuickPlayScreen(Screen parent) {
		this.parent = parent;
	}

	private static final float COL = 96;
	private static final float GAP = 8;

	private float left() {
		int n = Hypixel.GAMES.length;
		return (w - n * COL - (n - 1) * GAP) / 2;
	}

	@Override
	protected void layout() {
		float x = left();
		float top = h / 2 - 90;
		for (String[] game : Hypixel.GAMES) {
			float y = top + 26;
			for (int i = 1; i < game.length; i += 2) {
				String command = game[i + 1];
				add(new Btn(game[i], null, x, y, COL, 19, () -> go("/play " + command)));
				y += 23;
			}
			x += COL + GAP;
		}
		Object[] more = {"Play Again", Hypixel.lastPlay(), "Lobby", "/lobby", "Rejoin", "/rejoin", "Tip All", "/tip all", "Party Warp", "/party warp", "Party List", "/party list"};
		int n = more.length / 2;
		float bw = (Hypixel.GAMES.length * (COL + GAP) - GAP - (n - 1) * 6) / n;
		x = left();
		for (int i = 0; i < more.length; i += 2) {
			String command = (String) more[i + 1];
			add(new Btn((String) more[i], null, x, top + 178, bw, 20, () -> go(command))).enabled = command != null;
			x += bw + 6;
		}
	}

	private void go(String command) {
		Mc.open(null);
		Mc.say(command);
	}

	@Override
	protected void paint(float a) {
		Draw.rect(0, 0, w, h, Draw.alpha(0xB3000000, a));
		float top = h / 2 - 90;
		Fonts.center("Quick Play", w / 2, top - 22, 13, Fonts.SEMI, Draw.alpha(Theme.TEXT, a));
		float x = left();
		for (String[] game : Hypixel.GAMES) {
			Fonts.left(game[0], x, top + 14, 8, Fonts.MEDIUM, Draw.alpha(Theme.DIM, a));
			x += COL + GAP;
		}
		for (Btn b : btns) {
			b.render(a);
		}
	}

	@Override
	void typed(char chr, int key) {
		if (key == ESC) {
			Mc.open(parent);
		}
	}

	@Override
	boolean pauses() {
		return false;
	}
}
