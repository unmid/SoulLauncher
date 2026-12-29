package dev.soulclient.pvp;

import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.hud.McData;
import dev.soulclient.pvp.hud.McGfx;
import dev.soulclient.pvp.hud.Overlay;
import dev.soulclient.pvp.hud.PvpModules;
import dev.soulclient.pvp.hypixel.Game;
import dev.soulclient.pvp.hypixel.Hypixel;
import dev.soulclient.pvp.soul.Invites;
import dev.soulclient.pvp.soul.Link;
import dev.soulclient.pvp.soul.Toasts;
import dev.soulclient.pvp.ui.Draw;
import dev.soulclient.pvp.ui.HudEditScreen;
import dev.soulclient.pvp.ui.QuickPlayScreen;
import dev.soulclient.pvp.ui.SoulMenuScreen;
import dev.soulclient.pvp.ui.SoulScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.client.render.Window;
import net.minecraft.world.HitResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.Display;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

/** Soul Client for Minecraft 1.8.9. */
public final class SoulPvp implements ClientModInitializer {
	public static final Logger LOG = LogManager.getLogger("Soul Client");
	public static final String VERSION = FabricLoader.getInstance().getModContainer("soulclient-pvp")
			.map(m -> m.getMetadata().getVersion().getFriendlyString().replace("+mc", " · Minecraft ")).orElse("1.8.9");

	private static final String KEYS = "Soul Client";
	public static final KeyBinding MENU_KEY = new KeyBinding("Soul Menu", 54, KEYS);
	public static final KeyBinding HUD_KEY = new KeyBinding("Show/Hide HUD", 64, KEYS);
	public static final KeyBinding ZOOM_KEY = new KeyBinding("Zoom", 46, KEYS);
	public static final KeyBinding QUICK_KEY = new KeyBinding("Hypixel Quick Play", 34, KEYS);
	public static final KeyBinding AGAIN_KEY = new KeyBinding("Hypixel Play Again", 0, KEYS);
	public static final KeyBinding YES_KEY = new KeyBinding("Accept Invite", 21, KEYS);
	public static final KeyBinding NO_KEY = new KeyBinding("Deny Invite", 49, KEYS);
	public static final KeyBinding BEHIND_KEY = new KeyBinding("Look Behind", 47, KEYS);
	/** For Reconnect. */
	public static ServerListEntry lastServer;

	@Override
	public void onInitializeClient() {
		Cfg.load();
		PvpModules.register();
		Link.start();
		SoulHudApi.liveData = McData.INSTANCE;
		SoulHudApi.editorOpener = () -> Minecraft.getInstance().openScreen(new HudEditScreen(Minecraft.getInstance().screen));
	}

	public static KeyBinding[] keys() {
		return new KeyBinding[]{MENU_KEY, HUD_KEY, ZOOM_KEY, QUICK_KEY, AGAIN_KEY, YES_KEY, NO_KEY, BEHIND_KEY};
	}

	/** The view before Look Behind was pressed, or -1. */
	private static int before = -1;

	/** Every frame: while the key is held the camera looks back. */
	public static void lookBehind(Minecraft mc) {
		boolean held = mc.player != null && mc.screen == null && BEHIND_KEY.isPressed();
		if (held && before < 0) {
			before = mc.options.perspective;
			mc.options.perspective = 2;
		} else if (!held && before >= 0) {
			mc.options.perspective = before;
			before = -1;
		}
	}

	/** End of every client tick. */
	public static void tick(Minecraft mc) {
		if (mc.getCurrentServerEntry() != null) {
			lastServer = mc.getCurrentServerEntry();
		}
		if (mc.player == null || mc.world == null) {
			return;
		}
		Movement.tick(mc);
		Combat.tick(mc);
		Hypixel.tick();
		Game.tick();
		Link.tick();
		if (mc.screen != null) {
			return;
		}
		Invites.tick();
		if (AGAIN_KEY.consumeClick()) {
			Hypixel.playAgain();
		}
		while (HUD_KEY.consumeClick()) {
			SoulHudApi.toggle();
		}
		if (QUICK_KEY.consumeClick() && Hypixel.online()) {
			mc.openScreen(new QuickPlayScreen(null));
		} else if (MENU_KEY.consumeClick()) {
			mc.openScreen(new SoulMenuScreen(null));
		}
		swingWhileUsing(mc);
	}

	/** 1.7 let you punch blocks while blocking or eating. This is the look of it only: nothing is sent. */
	private static void swingWhileUsing(Minecraft mc) {
		LocalClientPlayerEntity p = mc.player;
		if (Cfg.OLD_ANIMATIONS.on() && p.hasItemInUse() && mc.options.attackKey.isPressed()
				&& mc.crosshairTarget != null && mc.crosshairTarget.type == HitResult.Type.BLOCK
				&& (!p.armSwinging || p.armSwingingTicks >= 3 || p.armSwingingTicks < 0)) {
			p.armSwingingTicks = -1;
			p.armSwinging = true;
		}
	}

	/** After Minecraft drew its own HUD. */
	public static void renderHud(Minecraft mc) {
		if (mc.options.hideGui || mc.player == null) {
			return;
		}
		Window w = new Window(mc);
		Draw.scale(w.getScale());
		if (!(mc.screen instanceof SoulScreen)) {
			Toasts.render(w.getWidth());
			Invites.render(w.getWidth(), -1, -1);
		}
		Overlay.crosshair(mc, w.getWidth(), w.getHeight());
		if (!mc.options.debugEnabled && !(mc.screen instanceof SoulScreen)) {
			SoulHudApi.render(McGfx.INSTANCE, McData.INSTANCE, w.getWidth(), w.getHeight());
		}
	}

	public static void windowIcon() {
		try {
			BufferedImage src = ImageIO.read(SoulPvp.class.getResourceAsStream("/assets/soulclient/icon.png"));
			Display.setIcon(new ByteBuffer[]{icon(src, 16), icon(src, 32)});
		} catch (Exception e) {
			LOG.warn("Couldn't set the window icon", e);
		}
	}

	private static ByteBuffer icon(BufferedImage src, int size) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(src, 0, 0, size, size, null);
		g.dispose();
		ByteBuffer out = ByteBuffer.allocateDirect(size * size * 4);
		for (int p : img.getRGB(0, 0, size, size, null, 0, size)) {
			out.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
		}
		out.flip();
		return out;
	}
}
