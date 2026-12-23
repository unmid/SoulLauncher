package dev.soulclient.pvp.ui;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.soulclient.pvp.SoulPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.client.options.ServerList;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Home screen: wallpaper, name, three buttons, your servers and your account. */
public final class SoulTitleScreen extends SoulScreen {
	private static final Identifier WALLPAPER = new Identifier("soulclient", "textures/gui/home.jpg");
	private static final float WALL_RATIO = 16f / 9f;
	private static final String HYPIXEL = "mc.hypixel.net";
	private static final int DOCK = 22;

	private static Identifier skin;
	private static final Map<String, Identifier> FAVICONS = new HashMap<>();

	private final List<Server> servers = new ArrayList<>();
	private float panX;
	private float panY;
	private Btn account;

	private static final class Server {
		ServerListEntry entry;
		Identifier icon;
		Btn btn;
	}

	@Override
	protected void layout() {
		float bw = Math.min(168, w * 0.4f);
		float x = (w - bw) / 2;
		float y = h * 0.47f;
		add(new Btn("Singleplayer", null, x, y, bw, 23, () -> minecraft.openScreen(new SelectWorldScreen(this))));
		add(new Btn("Multiplayer", null, x, y + 27, bw, 23, () -> minecraft.openScreen(new MultiplayerScreen(this))));
		add(new Btn("Quit", null, x, y + 54, bw, 23, () -> minecraft.stop()));

		float right = w - 14;
		right = corner("Settings", right, () -> minecraft.openScreen(new OptionsScreen(this, minecraft.options)));
		right = corner("Soul Menu", right, () -> minecraft.openScreen(new SoulMenuScreen(this)));
		String name = minecraft.getSession().getUsername();
		float nw = Fonts.width(name, 7.5f, Fonts.MEDIUM) + 14;
		account = new Btn(name, null, right - nw, 10, nw, 18, () -> { });
		loadSkin();
		loadServers();
	}

	private float corner(String label, float right, Runnable action) {
		float cw = Fonts.width(label, 7.2f, Fonts.MEDIUM);
		add(new Btn(label, null, right - cw, 10, cw, 18, action).bare());
		return right - cw - 16;
	}

	private void loadServers() {
		servers.clear();
		List<ServerListEntry> list = new ArrayList<>();
		ServerList saved = new ServerList(minecraft);
		ServerListEntry hypixel = null;
		for (int i = 0; i < saved.size(); i++) {
			ServerListEntry e = saved.get(i);
			if (e.ip != null && e.ip.toLowerCase().contains("hypixel.net")) {
				hypixel = hypixel == null ? e : hypixel;
			} else if (e.ip != null && !e.ip.isEmpty()) {
				list.add(e);
			}
		}
		list.add(0, hypixel != null ? hypixel : new ServerListEntry("Hypixel", HYPIXEL, false));
		int max = Math.max(1, Math.min(6, (int) ((h - 130) / (DOCK + 6))));
		float x = 14;
		int n = Math.min(max, list.size());
		float y = h / 2 - ((n + 1) * (DOCK + 6) - 6) / 2f;
		for (int i = 0; i < n; i++) {
			Server s = new Server();
			s.entry = list.get(i);
			s.icon = favicon(s.entry);
			s.btn = new Btn(null, Icons.GLOBE, x, y, DOCK, DOCK, () -> minecraft.openScreen(new ConnectScreen(this, minecraft, s.entry)))
					.tip(s.entry.name);
			add(s.btn);
			servers.add(s);
			y += DOCK + 6;
		}
		add(new Btn(null, Icons.PLUS, x, y, DOCK, DOCK, () -> minecraft.openScreen(new MultiplayerScreen(this))).tip("All servers").bare());
	}

	/** The 64x64 picture the server sent last time, if there is one. */
	private Identifier favicon(ServerListEntry e) {
		String data = e.getIcon();
		if (data == null || data.isEmpty()) {
			return null;
		}
		if (!FAVICONS.containsKey(data)) {
			Identifier id = null;
			try {
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(data)));
				if (img != null && img.getWidth() <= 256 && img.getHeight() <= 256) {
					id = minecraft.getTextureManager().register("soul_favicon", new DynamicTexture(img));
				}
			} catch (Exception ex) {
				SoulPvp.LOG.debug("Unreadable server icon for {}", e.ip);
			}
			FAVICONS.put(data, id);
		}
		return FAVICONS.get(data);
	}

	private void loadSkin() {
		if (skin != null) {
			return;
		}
		GameProfile profile = minecraft.getSession().getProfile();
		UUID id = profile.getId() == null ? new UUID(0, 0) : profile.getId();
		skin = DefaultSkinUtils.getDefaultSkin(id);
		if (minecraft.getSession().getAccessToken().length() < 32) {
			return; // offline account: no skin to look up
		}
		Thread t = new Thread(() -> {
			try {
				GameProfile full = minecraft.getSessionService().fillProfileProperties(profile, false);
				minecraft.executeTask(() -> minecraft.getSkinManager().register(full, (type, location, texture) -> {
					if (type == MinecraftProfileTexture.Type.SKIN) {
						skin = location;
					}
				}, false));
			} catch (Throwable e) {
				SoulPvp.LOG.debug("No skin for the home screen", e);
			}
		}, "Soul skin");
		t.setDaemon(true);
		t.start();
	}

	@Override
	protected void paint(float open) {
		// Wallpaper: cover the window, drift a little against the mouse.
		panX = ease(panX, (mx / w - 0.5f) * 0.02f);
		panY = ease(panY, (my / h - 0.5f) * 0.02f);
		wallpaper(w, h, panX, panY);

		float a = open;
		float ty = h * 0.33f;
		float size = Math.min(26, w * 0.05f);
		Fonts.spaced("SOUL CLIENT", w / 2, ty, size, Fonts.SEMI, Draw.alpha(Theme.TEXT, a), size * 0.22f);
		Fonts.center("1.8.9", w / 2, ty + size * 0.95f, 7.5f, Fonts.MEDIUM, Draw.alpha(0xB3FFFFFF, a));

		for (Btn b : btns) {
			if (!isServer(b)) {
				b.render(a);
			}
		}
		for (Server s : servers) {
			server(s, a);
		}
		account(a);
		Fonts.left("Soul Client " + SoulPvp.VERSION, 14, h - 13, 6.5f, Fonts.MEDIUM, Draw.alpha(0x80FFFFFF, a));
		Fonts.right("Not affiliated with Mojang or Microsoft", w - 14, h - 13, 6.5f, Fonts.MEDIUM, Draw.alpha(0x80FFFFFF, a));
		tooltip(a);
	}

	static void wallpaper(float w, float h, float panX, float panY) {
		float ratio = w / h;
		float uw = Math.min(1, ratio / WALL_RATIO) * 0.96f;
		float vh = Math.min(1, WALL_RATIO / ratio) * 0.96f;
		float u = (1 - uw) / 2 + panX;
		float v = (1 - vh) / 2 + panY;
		Draw.image(WALLPAPER, 0, 0, w, h, u, v, u + uw, v + vh, 0xFFFFFFFF);
		Draw.rect(0, 0, w, h, 0x8C000000);
	}

	private boolean isServer(Btn b) {
		for (Server s : servers) {
			if (s.btn == b) {
				return true;
			}
		}
		return false;
	}

	private void server(Server s, float a) {
		Btn b = s.btn;
		b.hover = ease(b.hover, b.over() ? 1 : 0);
		Draw.round(b.x, b.y, b.w, b.h, 3, Draw.alpha(Draw.mix(Theme.GLASS, 0xFFFFFFFF, b.hover), a));
		if (s.icon != null) {
			Draw.image(s.icon, b.x + 2, b.y + 2, b.w - 4, b.h - 4, 0, 0, 1, 1, Draw.alpha(0xFFFFFFFF, a));
		} else {
			Fonts.center(initials(s.entry.name), b.x + b.w / 2, b.y + b.h / 2, 9, Fonts.SEMI, Draw.alpha(Draw.mix(Theme.TEXT, Theme.INK, b.hover), a));
		}
	}

	private static String initials(String name) {
		StringBuilder out = new StringBuilder();
		for (String part : (name == null ? "" : name).replaceAll("\u00a7.", "").trim().split("[^A-Za-z0-9]+")) {
			if (!part.isEmpty() && out.length() < 2) {
				out.append(Character.toUpperCase(part.charAt(0)));
			}
		}
		return out.length() == 0 ? "?" : out.toString();
	}

	private void account(float a) {
		Btn b = account;
		int white = Draw.alpha(0xFFFFFFFF, a);
		Minecraft.getInstance().getTextureManager().bind(skin);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
		// Skins are 64x64 or the old 64x32; the head is 8 pixels at (8,8) in both.
		float vs = 64f / Math.max(32, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) * 64
				/ Math.max(1, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH)));
		float f = 0.125f;
		Draw.image(skin, b.x, b.y + 4.5f, 9, 9, f, f * vs, f * 2, f * 2 * vs, white);
		Draw.image(skin, b.x, b.y + 4.5f, 9, 9, f * 5, f * vs, f * 6, f * 2 * vs, white);
		Fonts.left(b.label, b.x + 14, b.y + b.h / 2, 7.5f, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
	}

	@Override
	protected void keyPressed(char chr, int key) {
		// Escape has nowhere to go from the home screen.
	}

	@Override
	public boolean shouldPauseGame() {
		return false;
	}

	/** Vanilla checks for this type when it returns to the menu. */
	public static boolean replaces(Object screen) {
		return screen != null && screen.getClass() == TitleScreen.class;
	}
}
