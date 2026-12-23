package dev.soulclient.pvp.ui;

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
		float top = h / 2 - 78;
		for (String[] game : Hypixel.GAMES) {
			float y = top + 26;
			for (int i = 1; i < game.length; i += 2) {
				String command = game[i + 1];
				add(new Btn(game[i], null, x, y, COL, 19, () -> go("/play " + command)));
				y += 23;
			}
			x += COL + GAP;
		}
		float bw = 96;
		float y = top + 156;
		add(new Btn("Lobby", null, w / 2 - bw - 4, y, bw, 20, () -> go("/lobby")));
		add(new Btn("Rejoin", null, w / 2 + 4, y, bw, 20, () -> go("/rejoin")));
	}

	private void go(String command) {
		minecraft.openScreen(null);
		if (minecraft.player != null) {
			minecraft.player.sendChat(command);
		}
	}

	@Override
	protected void paint(float a) {
		Draw.rect(0, 0, w, h, Draw.alpha(0xB3000000, a));
		float top = h / 2 - 78;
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
	protected void keyPressed(char chr, int key) {
		if (key == 1) {
			minecraft.openScreen(parent);
		}
	}

	@Override
	public boolean shouldPauseGame() {
		return false;
	}
}
