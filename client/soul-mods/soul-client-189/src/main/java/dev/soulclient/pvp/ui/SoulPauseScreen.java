package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.hypixel.Hypixel;
import net.minecraft.client.gui.screen.menu.StatsScreen;
import net.minecraft.client.gui.screen.menu.AchievementsScreen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.world.OpenToLanScreen;

/** Escape menu in the Soul style; every vanilla action is still here. */
public final class SoulPauseScreen extends SoulScreen {
	@Override
	protected void layout() {
		float bw = 190;
		float half = (bw - 4) / 2;
		float x = (w - bw) / 2;
		float y = h * 0.34f;
		add(new Btn("Back to Game", null, x, y, bw, 22, () -> minecraft.openScreen(null)));
		add(new Btn("Settings", null, x, y + 26, half, 22, () -> minecraft.openScreen(new OptionsScreen(this, minecraft.options))));
		add(new Btn("Soul Menu", null, x + half + 4, y + 26, half, 22, () -> minecraft.openScreen(new SoulMenuScreen(this))));
		add(new Btn("Edit HUD", null, x, y + 52, half, 22, () -> minecraft.openScreen(new HudEditScreen(this))));
		if (Hypixel.online()) {
			add(new Btn("Quick Play", null, x + half + 4, y + 52, half, 22, () -> minecraft.openScreen(new QuickPlayScreen(this))));
		} else {
			Btn lan = add(new Btn("Open to LAN", null, x + half + 4, y + 52, half, 22, () -> minecraft.openScreen(new OpenToLanScreen(this))));
			lan.enabled = minecraft.isSingleplayer() && !minecraft.getServer().isPublished();
		}
		add(new Btn("Achievements", null, x, y + 78, half, 22, () -> minecraft.openScreen(new AchievementsScreen(this, minecraft.player.getStats()))));
		add(new Btn("Statistics", null, x + half + 4, y + 78, half, 22, () -> minecraft.openScreen(new StatsScreen(this, minecraft.player.getStats()))));
		add(new Btn(minecraft.isIntegratedServerRunning() ? "Save and Quit" : "Disconnect", null, x, y + 104, bw, 22, this::leave));
	}

	private void leave() {
		boolean single = minecraft.isIntegratedServerRunning();
		minecraft.world.disconnect();
		minecraft.setWorld(null);
		minecraft.openScreen(single ? new TitleScreen() : new MultiplayerScreen(new TitleScreen()));
	}

	@Override
	protected void paint(float a) {
		Draw.rect(0, 0, w, h, Draw.alpha(0x99000000, a));
		Fonts.spaced("SOUL CLIENT", w / 2, h * 0.34f - 30, 13, Fonts.SEMI, Draw.alpha(Theme.TEXT, a), 2.8f);
		String where = minecraft.isIntegratedServerRunning() ? "Singleplayer"
				: minecraft.getCurrentServerEntry() != null ? minecraft.getCurrentServerEntry().ip : "";
		Fonts.center(where, w / 2, h * 0.34f - 15, 7, Fonts.MEDIUM, Draw.alpha(Theme.DIM, a));
		for (Btn b : btns) {
			b.render(a);
		}
	}
}
