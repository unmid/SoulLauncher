package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.hypixel.Hypixel;

/** Escape menu in the Soul style; every vanilla action is still here. */
public final class SoulPauseScreen extends SoulScreen {
	@Override
	protected void layout() {
		float bw = 220;
		float half = (bw - 4) / 2;
		float x = (w - bw) / 2;
		float y = h * 0.34f;
		add(new Btn("Back to Game", Icons.PLAY, x, y, bw, 22, () -> Mc.open(null)));
		add(new Btn("Settings", Icons.GEAR, x, y + 26, half, 22, () -> Mc.open(Mc.options(this))));
		add(new Btn("Soul Menu", Icons.SOUL, x + half + 4, y + 26, half, 22, () -> Mc.open(new SoulMenuScreen(this))));
		add(new Btn("Edit HUD", Icons.LAYOUT, x, y + 52, half, 22, () -> Mc.open(new HudEditScreen(this))));
		if (Hypixel.online()) {
			add(new Btn("Quick Play", Icons.BOLT, x + half + 4, y + 52, half, 22, () -> Mc.open(new QuickPlayScreen(this))));
		} else {
			Btn lan = add(new Btn("Open to LAN", Icons.GLOBE, x + half + 4, y + 52, half, 22, () -> Mc.open(Mc.lan(this))));
			lan.enabled = Mc.canOpenToLan();
		}
		add(new Btn(Mc.ACHIEVEMENTS, Icons.TROPHY, x, y + 78, half, 22, () -> Mc.open(Mc.achievements(this))));
		add(new Btn("Statistics", Icons.CHART, x + half + 4, y + 78, half, 22, () -> Mc.open(Mc.statistics(this))));
		add(new Btn(Mc.singleplayer() ? "Save and Quit" : "Disconnect", Icons.POWER, x, y + 104, bw, 22, Mc::leave));
	}

	@Override
	protected void paint(float a) {
		Draw.rect(0, 0, w, h, Draw.alpha(0x99000000, a));
		Draw.image(Draw.file("/assets/soulclient/icon.png"), w / 2 - 15, h * 0.34f - 72, 30, 30, 0, 0, 1, 1, Draw.alpha(0xFFFFFFFF, a));
		Fonts.spaced("SOUL CLIENT", w / 2, h * 0.34f - 30, 13, Fonts.SEMI, Draw.alpha(Theme.TEXT, a), 2.8f);
		String where = Mc.singleplayer() ? "Singleplayer" : Mc.server();
		Fonts.center(where, w / 2, h * 0.34f - 15, 7, Fonts.MEDIUM, Draw.alpha(Theme.DIM, a));
		for (Btn b : btns) {
			b.render(a);
		}
	}
}
