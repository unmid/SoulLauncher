package dev.soulclient.pvp.soul;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.SoulPvp;
import dev.soulclient.pvp.hypixel.Game;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Talks to the Soul Launcher that started the game. Accounts, friends and
 * online services all live there; the game only says who is near and gets
 * back what they wear.
 */
public final class Link {
	private Link() {
	}

	public static final class Played {
		public long t;
		public String server = "";
		public String game = "";
		public String map = "";
		/** "won", "lost" or empty. */
		public String result = "";
		public List<String> lines = Collections.emptyList();
		public int minutes;
	}

	public static final class Account {
		public String id;
		public String name;
		public boolean offline;
		public boolean active;
	}

	/** What the launcher sent last. Never changed after it is made. */
	public static final class State {
		public boolean on;
		public boolean online;
		public int coins;
		/** Minutes played today. */
		public int today;
		public List<Account> accounts = Collections.emptyList();
		/** With the official cape when nothing of ours covers it. */
		public Look look = Look.NONE;
		/** Official capes of this account. */
		public List<Item> capes = Collections.emptyList();
		public Set<String> unlocked = Collections.emptySet();
		Map<UUID, Look> looks = Collections.emptyMap();
	}

	public static String span(int min) {
		return min < 60 ? min + " min" : min < 2880 ? min / 60 + " h" + (min < 600 && min % 60 > 0 ? " " + min % 60 + " min" : "") : min / 1440 + " days";
	}

	private static final class Msg {
		String t;
		boolean on;
		boolean online;
		int coins;
		int today;
		List<Account> accounts;
		String name;
		String uuid;
		String token;
		String kind;
		Map<String, String> look;
		Set<String> unlocked;
		Map<String, Map<String, String>> looks;
		String title;
		String text;
		String address;
		String skin;
		boolean slim;
		List<Item> capes;
	}

	private static final int NEAR = 64;
	private static final int MAX_PLAYERS = 100;
	private static final Gson GSON = new Gson();
	private static final BlockingQueue<String> OUT = new LinkedBlockingQueue<>(200);
	private static volatile State state = new State();
	private static volatile boolean connected;
	private static int ticks;
	private static long movedAt;
	private static float yaw;
	private static float pitch;
	private static Set<String> near = Collections.emptySet();
	private static List<String> told = Collections.emptyList();

	public static State state() {
		return state;
	}

	/** Started by Soul Launcher, as opposed to another launcher or an old version. */
	public static boolean connected() {
		return connected;
	}

	public static void start() {
		String address = System.getenv("SOUL_LAUNCHER");
		if (address == null || address.indexOf(':') < 0) {
			return;
		}
		Thread t = new Thread(() -> run(address), "Soul Launcher link");
		t.setDaemon(true);
		t.start();
	}

	private static void run(String address) {
		int at = address.indexOf(':');
		try (Socket s = new Socket(InetAddress.getLoopbackAddress(), Integer.parseInt(address.substring(0, at)))) {
			s.setTcpNoDelay(true);
			while (!Mc.ready()) {
				Thread.sleep(200);
			}
			JsonObject hello = new JsonObject();
			hello.addProperty("token", address.substring(at + 1));
			hello.addProperty("uuid", Mc.uuid());
			OutputStream out = s.getOutputStream();
			write(out, hello.toString());
			Thread writer = new Thread(() -> {
				try {
					while (true) {
						write(out, OUT.take());
					}
				} catch (Exception e) {
					// The reader notices the closed line and cleans up.
				}
			}, "Soul Launcher link out");
			writer.setDaemon(true);
			writer.start();
			BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
			for (String line = in.readLine(); line != null; line = in.readLine()) {
				connected = true;
				receive(line);
			}
			writer.interrupt();
		} catch (Exception e) {
			SoulPvp.LOG.info("Soul Launcher link closed: {}", e.toString());
		}
		// The launcher was closed: keep our own look, everything else is stale.
		connected = false;
		State old = state;
		State s = new State();
		s.look = old.look;
		state = s;
	}

	private static void write(OutputStream out, String line) throws java.io.IOException {
		out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
		out.flush();
	}

	private static void receive(String line) {
		try {
			Msg m = GSON.fromJson(line, Msg.class);
			if ("toast".equals(m.t)) {
				Accounts.failed();
				Toasts.add(m.title, m.text);
			} else if ("state".equals(m.t)) {
				State s = new State();
				s.on = m.on;
				s.accounts = m.accounts == null ? s.accounts : m.accounts;
				if (m.on) {
					s.online = m.online;
					s.coins = m.coins;
					s.today = m.today;
					s.look = Look.of(m.look);
					s.unlocked = m.unlocked;
					s.looks = new HashMap<>();
					for (Map.Entry<String, Map<String, String>> e : m.looks.entrySet()) {
						s.looks.put(uuid(e.getKey()), Look.of(e.getValue()));
					}
				}
				if (m.capes != null) {
					s.capes = m.capes;
					for (Item cape : m.capes) {
						cape.slot = "cape";
						cape.rarity = "official";
						cape.frames = 1;
						if (cape.active && s.look.cape == null && !s.look.wings()) {
							s.look = s.look.with(cape);
						}
					}
				}
				state = s;
				if (m.skin != null) {
					Mc.savedSkin(m.skin, m.slim);
				}
			} else if ("session".equals(m.t)) {
				Accounts.use(m.name, m.uuid.replace("-", ""), m.token, m.kind);
			} else if ("join".equals(m.t)) {
				// Join was clicked in the launcher.
				Mc.later(() -> Mc.join(m.address));
			}
		} catch (RuntimeException e) {
			SoulPvp.LOG.warn("Unreadable line from the launcher", e);
		}
	}

	private static UUID uuid(String plain) {
		return new UUID(Long.parseUnsignedLong(plain.substring(0, 16), 16), Long.parseUnsignedLong(plain.substring(16), 16));
	}

	/** Ask the launcher to do something; the answer comes back as a new state or a toast. */
	public static void act(String what, String... fields) {
		JsonObject o = new JsonObject();
		o.addProperty("do", what);
		for (int i = 0; i < fields.length; i += 2) {
			o.addProperty(fields[i], fields[i + 1]);
		}
		OUT.offer(o.toString());
	}

	static void send(Object message) {
		if (connected) {
			OUT.offer(GSON.toJson(message));
		}
	}

	/** A finished game, for "last games". */
	public static void played(Played p) {
		JsonObject o = GSON.toJsonTree(p).getAsJsonObject();
		o.addProperty("t", "played");
		send(o);
	}

	public static void tick() {
		if (!connected) {
			return;
		}
		// Standing still in an AFK pool isn't playing: only looking around counts.
		if (Mc.yaw() != yaw || Mc.pitch() != pitch) {
			yaw = Mc.yaw();
			pitch = Mc.pitch();
			movedAt = System.currentTimeMillis();
		}
		ticks++;
		if (ticks % 20 != 0) {
			return;
		}
		Set<String> now = Mc.near(NEAR, MAX_PLAYERS);
		List<String> doing = new ArrayList<>(Game.lines());
		doing.add(Game.name());
		doing.add(Game.map());
		if (ticks % 100 != 0 && now.equals(near) && doing.equals(told)) {
			return;
		}
		near = now;
		told = doing;
		Map<String, Object> beat = new HashMap<>();
		beat.put("t", "beat");
		beat.put("active", Mc.focused() && System.currentTimeMillis() - movedAt < 60_000);
		beat.put("server", Mc.server());
		beat.put("players", now);
		beat.put("game", Game.name());
		beat.put("map", Game.map());
		beat.put("lines", Game.lines());
		OUT.offer(GSON.toJson(beat));
	}
}
