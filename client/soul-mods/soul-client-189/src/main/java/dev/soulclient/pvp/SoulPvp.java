package dev.soulclient.pvp;

import dev.soulclient.hud.core.HudModule;
import dev.soulclient.hud.core.HudStyle;
import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.hud.McData;
import dev.soulclient.pvp.hud.McGfx;
import dev.soulclient.pvp.hud.Overlay;
import dev.soulclient.pvp.hud.PvpModules;
import dev.soulclient.pvp.hypixel.Hypixel;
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

	@Override
	public void onInitializeClient() {
		Cfg.load();
		SoulHudApi.register(PvpModules.all());
		// Counters stack in the top left. Armor sits by the hotbar, because 1.8.9 servers
		// fill the right side with a scoreboard.
		for (HudModule m : SoulHudApi.modules()) {
			switch (m.id) {
				case "watermark": m.defaults(false, 4, 222); break;
				case "fps": m.defaults(true, 4, 4); break;
				case "cps": m.defaults(true, 4, 22); break;
				case "ping": m.defaults(true, 4, 40); break;
				case "coords": m.defaults(true, 4, 58); break;
				case "server": m.defaults(false, 4, 186); break;
				case "armor": m.defaults(true, -80, -4); break;
				default:
			}
		}
		HudStyle.accentIndex = 6; // grey labels, white values; the saved choice wins
		SoulHudApi.liveData = McData.INSTANCE;
		SoulHudApi.editorOpener = () -> Minecraft.getInstance().openScreen(new HudEditScreen(Minecraft.getInstance().screen));
	}

	public static KeyBinding[] keys() {
		return new KeyBinding[]{MENU_KEY, HUD_KEY, ZOOM_KEY, QUICK_KEY};
	}

	/** End of every client tick. */
	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.world == null) {
			return;
		}
		Movement.tick(mc);
		Combat.tick(mc);
		Hypixel.tick();
		if (mc.screen != null) {
			return;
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
