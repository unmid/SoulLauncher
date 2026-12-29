package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.SoulPvp;
import dev.soulclient.pvp.soul.Accounts;
import dev.soulclient.pvp.soul.Link;
import dev.soulclient.pvp.soul.Look;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Home screen: wallpaper, name, three buttons, your servers and your account. */
public final class SoulTitleScreen extends SoulScreen {
	private static final String WALLPAPER = "/assets/soulclient/textures/gui/home.jpg";
	private static final float WALL_RATIO = 16f / 9f;
	private static final String HYPIXEL = "mc.hypixel.net";
	private static final int DOCK = 22;

	private static final Map<String, Integer> FAVICONS = new HashMap<>();

	private final List<Server> servers = new ArrayList<>();
	private float panX;
	private float panY;
	private Btn account;
	private Btn locker;
	/** Degrees the character was turned by hand. */
	private float drag;
	private float lastX;
	private long letGo;
	private boolean turning;
	private boolean pressing;
	private Link.State dressed;
	/** Account list. */
	private boolean open;
	private final Map<Btn, Link.Account> rows = new LinkedHashMap<>();
	private int known;

	private static final class Server {
		Mc.Entry entry;
		int icon;
		Btn btn;
	}

	@Override
	protected void layout() {
		float bw = Math.min(180, w * 0.4f);
		float x = (w - bw) / 2;
		float y = h * 0.47f;
		add(new Btn("Singleplayer", Icons.PLAY, x, y, bw, 26, () -> Mc.open(Mc.worlds(this))));
		add(new Btn("Multiplayer", Icons.GLOBE, x, y + 31, bw, 26, () -> Mc.open(Mc.servers(this))));
		add(new Btn("Soul Menu", Icons.SOUL, x, y + 62, bw / 2 - 2.5f, 24, () -> Mc.open(new SoulMenuScreen(this))));
		add(new Btn("Quit", Icons.POWER, x + bw / 2 + 2.5f, y + 62, bw / 2 - 2.5f, 24, Mc::quit));
		float side = Math.min(104, (w - bw) / 2 - 24);
		locker = add(new Btn("Locker", Icons.SHIRT, w - 20 - side, h * 0.72f, side, 24, () -> Mc.open(SoulMenuScreen.locker(this))));

		float right = w - 14;
		right = corner("Settings", right, () -> Mc.open(Mc.options(this)));
		String name = Mc.name();
		float nw = Fonts.width(name, 7.5f, Fonts.MEDIUM) + 14;
		account = new Btn(name, null, right - nw - 9, 10, nw + 9, 18, () -> {
			open = !open;
			start();
		});
		account.enabled = Link.state().accounts.size() > 1;
		add(account);
		loadServers();
		rows.clear();
		List<Link.Account> all = Link.state().accounts;
		if (!open || all.size() < 2) {
			return;
		}
		float rw = Math.max(124, account.w + 10);
		for (int i = 0; i < Math.min(8, all.size()); i++) {
			Link.Account a = all.get(i);
			Btn b = new Btn(a.name, null, account.x + account.w - rw + 4, account.y + 24 + i * 19, rw, 18, () -> {
				open = false;
				if (!isPlaying(a)) {
					Accounts.ask(a.id);
				}
				start();
			});
			btns.add(0, b); // above what lies under the list
			rows.put(b, a);
		}
	}

	private float corner(String label, float right, Runnable action) {
		float cw = Fonts.width(label, 7.2f, Fonts.MEDIUM);
		add(new Btn(label, null, right - cw, 10, cw, 18, action).bare());
		return right - cw - 16;
	}

	private void loadServers() {
		servers.clear();
		List<Mc.Entry> list = new ArrayList<>();
		Mc.Entry hypixel = null;
		for (Mc.Entry e : Mc.savedServers()) {
			if (e.ip != null && e.ip.toLowerCase().contains("hypixel.net")) {
				hypixel = hypixel == null ? e : hypixel;
			} else if (e.ip != null && !e.ip.isEmpty()) {
				list.add(e);
			}
		}
		list.add(0, hypixel != null ? hypixel : new Mc.Entry("Hypixel", HYPIXEL, null));
		int max = Math.max(1, Math.min(6, (int) ((h - 130) / (DOCK + 6))));
		float x = 14;
		int n = Math.min(max, list.size());
		float y = h / 2 - ((n + 1) * (DOCK + 6) - 6) / 2f;
		for (int i = 0; i < n; i++) {
			Server s = new Server();
			s.entry = list.get(i);
			s.icon = favicon(s.entry);
			s.btn = new Btn(null, Icons.GLOBE, x, y, DOCK, DOCK, () -> Mc.connect(this, s.entry))
					.tip(s.entry.name);
			add(s.btn);
			servers.add(s);
			y += DOCK + 6;
		}
		add(new Btn(null, Icons.PLUS, x, y, DOCK, DOCK, () -> Mc.open(Mc.servers(this))).tip("All servers").bare());
	}

	/** The 64x64 picture the server sent last time, if there is one. */
	private static int favicon(Mc.Entry e) {
		String data = e.icon;
		if (data == null || data.isEmpty()) {
			return 0;
		}
		if (!FAVICONS.containsKey(data)) {
			int id = 0;
			try {
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(data)));
				if (img != null && img.getWidth() <= 256 && img.getHeight() <= 256) {
					id = Gl.upload(img, true);
				}
			} catch (Exception ex) {
				SoulPvp.LOG.debug("Unreadable server icon for {}", e.ip);
			}
			FAVICONS.put(data, id);
		}
		return FAVICONS.get(data);
	}

	@Override
	protected void paint(float open) {
		if (Accounts.apply()) {
			start();
		}
		if (dressed != Link.state()) {
			dressed = Link.state();
			start();
		}
		if (known != Link.state().accounts.size()) {
			known = Link.state().accounts.size();
			start(); // the launcher's list arrived
		}
		// Wallpaper: cover the window, drift a little against the mouse.
		panX = ease(panX, (mx / w - 0.5f) * 0.02f);
		panY = ease(panY, (my / h - 0.5f) * 0.02f);
		wallpaper(w, h, panX, panY);

		float a = open;
		float ty = h * 0.33f;
		float size = Math.min(30, w * 0.055f);
		Draw.image(Draw.file("/assets/soulclient/icon.png"), w / 2 - 19, ty - size - 32, 38, 38, 0, 0, 1, 1, Draw.alpha(0xFFFFFFFF, a));
		Fonts.spaced("SOUL CLIENT", w / 2, ty, size, Fonts.SEMI, Draw.alpha(Theme.TEXT, a), size * 0.22f);
		Fonts.center(Mc.VERSION, w / 2, ty + size * 0.92f, 8.5f, Fonts.SEMI, Draw.alpha(Theme.GOLD, a));

		for (Btn b : btns) {
			if (!isServer(b) && b != account && !rows.containsKey(b)) {
				b.render(a);
			}
		}
		for (Server s : servers) {
			server(s, a);
		}
		account(a);
		me(a);
		Fonts.left("Soul Client " + SoulPvp.VERSION, 14, h - 13, 6.5f, Fonts.MEDIUM, Draw.alpha(0x80FFFFFF, a));
		Fonts.right("Not affiliated with Mojang or Microsoft", w - 14, h - 13, 6.5f, Fonts.MEDIUM, Draw.alpha(0x80FFFFFF, a));
		tooltip(a);
		accounts(a);
	}

	/** Our own character in what it wears, with the Locker and the coins below. */
	private void me(float a) {
		float cx = locker.x + locker.w / 2;
		float feet = locker.y - 12;
		float size = Math.min(62, h * 0.17f);
		boolean over = Math.abs(mx - cx) < size * 0.8f && my > feet - size * 2.2f && my < feet + 4;
		if (Mc.mouseDown() && (turning || over && !pressing)) {
			turning = true;
			drag += (mx - lastX) * 1.6f;
			letGo = System.currentTimeMillis();
		} else {
			turning = false;
			if (System.currentTimeMillis() - letGo > 4000) {
				// Back to the front, the short way.
				drag -= 360 * Math.round(drag / 360);
				drag = ease(drag, 0);
			}
		}
		pressing = Mc.mouseDown();
		lastX = mx;
		Draw.round(cx - size * 0.5f, feet - 3, size, 7, 3.5f, Draw.alpha(0x73000000, a));
		Look.preview = Link.state().look;
		Look.turn = drag + 24 * (float) Math.sin(System.currentTimeMillis() / 1800.0);
		Mc.drawMe(cx, feet, size);
		Look.preview = null;
		if (Link.state().on) {
			coins(cx, locker.y + locker.h + 14, a);
		}
	}

	/** A coin, how many, and their name. */
	private void coins(float cx, float y, float a) {
		String n = String.format("%,d", Link.state().coins);
		float nw = Fonts.width(n, 9.5f, Fonts.SEMI);
		float all = 14 + nw + 5 + Fonts.width("Soul Coins", 7.5f, Fonts.MEDIUM);
		float x = cx - all / 2;
		SoulMenuScreen.coin(x + 5, y, 5, a);
		Fonts.left(n, x + 14, y, 9.5f, Fonts.SEMI, Draw.alpha(Theme.GOLD, a));
		Fonts.left("Soul Coins", x + 14 + nw + 5, y, 7.5f, Fonts.MEDIUM, Draw.alpha(0xFFE0E0E0, a));
	}

	private boolean isPlaying(Link.Account a) {
		return a.name.equals(Mc.name());
	}

	private void accounts(float a) {
		if (rows.isEmpty()) {
			return;
		}
		Btn first = rows.keySet().iterator().next();
		Draw.round(first.x - 4, first.y - 4, first.w + 8, rows.size() * 19 + 7, 4, Draw.alpha(Theme.PANEL, a));
		for (Map.Entry<Btn, Link.Account> e : rows.entrySet()) {
			Btn b = e.getKey();
			boolean on = isPlaying(e.getValue());
			b.hover = ease(b.hover, b.over() ? 1 : 0);
			Draw.round(b.x, b.y, b.w, b.h, 3, Draw.alpha(0x24FFFFFF, b.hover * a));
			Fonts.left(b.label, b.x + 7, b.y + 9, 7.5f, on ? Fonts.SEMI : Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
			Fonts.right(on ? "Playing" : e.getValue().offline ? "Offline" : "Microsoft", b.x + b.w - 7, b.y + 9, 6.5f, Fonts.MEDIUM, Draw.alpha(on ? Theme.TEXT : Theme.DIM, a));
		}
	}

	static void wallpaper(float w, float h, float panX, float panY) {
		float ratio = w / h;
		float uw = Math.min(1, ratio / WALL_RATIO) * 0.96f;
		float vh = Math.min(1, WALL_RATIO / ratio) * 0.96f;
		float u = (1 - uw) / 2 + panX;
		float v = (1 - vh) / 2 + panY;
		Draw.image(Draw.file(WALLPAPER), 0, 0, w, h, u, v, u + uw, v + vh, 0xFFFFFFFF);
		Scene.draw(w, h, u, v, u + uw, v + vh);
		// Dark where text stands, clear in between: the scene should be seen.
		Draw.rect(0, 0, w, h, 0x33000000);
		Draw.gradient(0, 0, w, h * 0.45f, 0x8C000000, 0x00000000, true);
		Draw.gradient(0, h * 0.55f, w, h * 0.45f, 0x00000000, 0xA6000000, true);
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
		Draw.round(b.x, b.y, b.w, b.h, 3, Draw.alpha(Draw.mix(Theme.GLASS, Theme.GOLD, b.hover), a));
		if (s.icon != 0) {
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
		Mc.head(b.x, b.y + 4.5f, 9, Draw.alpha(0xFFFFFFFF, a));
		boolean wait = Accounts.asked() != null;
		Fonts.left(wait ? "Switching" : b.label, b.x + 14, b.y + b.h / 2, 7.5f, Fonts.MEDIUM, Draw.alpha(b.enabled && b.over() ? 0xFFFFFFFF : 0xFFE0E0E0, a));
		if (b.enabled && !wait) {
			Draw.slice(b.x + b.w - 3, b.y + b.h / 2 + 2, 4, -42, 42, Draw.alpha(Theme.DIM, a));
		}
	}

	@Override
	void typed(char chr, int key) {
		// Escape has nowhere to go from the home screen.
	}

	@Override
	boolean pauses() {
		return false;
	}
}
