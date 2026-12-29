package dev.soulclient.pvp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Every client setting, declared once: the Soul menu, the config file and the game all read this list. */
public final class Cfg {
	private Cfg() {
	}

	public enum Tab { PVP, VISUAL, PERFORMANCE, HYPIXEL, CHAT, LOCKER }

	/** One setting. {@code choices == null && max == 0} is a plain switch. */
	public static final class Opt {
		public final Tab tab;
		public final String id;
		public final String name;
		public final String desc;
		public final double min;
		public final double max;
		public final double step;
		public final String unit;
		public final String[] choices;
		private final double def;
		private double value;

		private Opt(Tab tab, String id, String name, String desc, double def, double min, double max, double step, String unit, String... choices) {
			this.tab = tab;
			this.id = id;
			this.name = name;
			this.desc = desc;
			this.def = def;
			this.min = min;
			this.max = max;
			this.step = step;
			this.unit = unit;
			this.choices = choices.length == 0 ? null : choices;
			this.value = def;
			ALL.add(this);
		}

		public boolean isSwitch() {
			return choices == null && max == 0;
		}

		public boolean on() {
			return value != 0;
		}

		public int index() {
			return (int) value;
		}

		public double get() {
			return value;
		}

		public String choice() {
			return choices[index()];
		}

		public void set(double v) {
			if (Double.isNaN(v)) {
				return;
			}
			double hi = choices != null ? choices.length - 1 : isSwitch() ? 1 : max;
			double lo = isSwitch() || choices != null ? 0 : min;
			double st = isSwitch() || choices != null ? 1 : step;
			value = Math.max(lo, Math.min(hi, lo + Math.round((v - lo) / st) * st));
		}

		public void reset() {
			value = def;
		}

		/** Switches flip; choices move on by {@code dir}. */
		public void cycle(int dir) {
			set(choices == null ? (on() ? 0 : 1) : Math.floorMod(index() + dir, choices.length));
		}
	}

	public static final List<Opt> ALL = new ArrayList<>();

	private static Opt toggle(Tab tab, String id, String name, String desc, boolean on) {
		return new Opt(tab, id, name, desc, on ? 1 : 0, 0, 0, 0, "");
	}

	private static Opt choice(Tab tab, String id, String name, String desc, int def, String... choices) {
		return new Opt(tab, id, name, desc, def, 0, 0, 0, "", choices);
	}

	private static Opt slider(Tab tab, String id, String name, String desc, double def, double min, double max, double step, String unit) {
		return new Opt(tab, id, name, desc, def, min, max, step, unit);
	}

	// ---- PvP -----------------------------------------------------------------
	public static final Opt TOGGLE_SPRINT = toggle(Tab.PVP, "toggleSprint", "Toggle Sprint", "Sprint without holding the key", true);
	public static final Opt TOGGLE_SNEAK = toggle(Tab.PVP, "toggleSneak", "Toggle Sneak", "Tap once to stay crouched", false);
	public static final Opt OLD_ANIMATIONS = toggle(Tab.PVP, "oldAnimations", "1.7 Animations", "Block-hit like in 1.7", true);
	public static final Opt ZOOM = slider(Tab.PVP, "zoom", "Zoom", "Hold the zoom key (C); scroll to zoom further", 4, 2, 10, 0.5, "x");
	public static final Opt CROSSHAIR = choice(Tab.PVP, "crosshair", "Crosshair", "Shape of the crosshair", 0, "Vanilla", "Cross", "Dot", "Circle", "T-shape");
	public static final Opt CROSSHAIR_SIZE = slider(Tab.PVP, "crosshairSize", "Crosshair Size", "For custom shapes", 5, 2, 12, 1, "px");
	public static final Opt CROSSHAIR_GAP = slider(Tab.PVP, "crosshairGap", "Crosshair Gap", "Space in the middle", 2, 0, 8, 1, "px");
	public static final Opt CROSSHAIR_COLOR = choice(Tab.PVP, "crosshairColor", "Crosshair Color", "Turns red on a target in reach", 0, "White", "Cyan", "Green", "Yellow", "Pink");
	public static final Opt LOW_FIRE = toggle(Tab.PVP, "lowFire", "Low Fire", "Fire covers less of the screen", true);

	// ---- visuals -------------------------------------------------------------
	public static final Opt SMOOTH_FONT = toggle(Tab.VISUAL, "smoothFont", "Smooth HUD Font", "Clean modern HUD text", true);
	public static final Opt FULLBRIGHT = toggle(Tab.VISUAL, "fullbright", "Fullbright", "See clearly in caves and at night", false);
	public static final Opt BLOCK_OUTLINE = choice(Tab.VISUAL, "blockOutline", "Block Outline", "Color of the block you look at", 0, "Vanilla", "White", "Accent", "Black", "Rainbow", "Off");
	public static final Opt OUTLINE_WIDTH = slider(Tab.VISUAL, "outlineWidth", "Outline Width", "For colored outlines", 2, 1, 6, 0.5, "px");
	public static final Opt SCOREBOARD = choice(Tab.VISUAL, "scoreboard", "Scoreboard", "Clean hides the red numbers", 1, "Vanilla", "Clean", "Hidden");
	public static final Opt OWN_NAMETAG = toggle(Tab.VISUAL, "ownNametag", "Own Name Tag", "See your name tag in third person", true);
	public static final Opt TIME = choice(Tab.VISUAL, "time", "World Time", "Only changes what you see", 0, "Server", "Morning", "Noon", "Sunset", "Night");
	public static final Opt SCENES = toggle(Tab.VISUAL, "scenes", "Moving Home Screen", "Off shows a still picture", true);
	public static final Opt NO_WEATHER = toggle(Tab.VISUAL, "noWeather", "Clear Weather", "No rain or snow, more FPS", true);

	public static final Opt MOTION_BLUR = slider(Tab.VISUAL, "motionBlur", "Motion Blur", "Smooth trails when you look around; 0 is off", 0, 0, 80, 5, "%");
	public static final Opt ITEM_PHYSICS = toggle(Tab.VISUAL, "itemPhysics", "Item Physics", "Dropped items tumble and lie on the ground", true);
	public static final Opt HIT_COLOR = choice(Tab.VISUAL, "hitColor", "Hit Color", "Color of whoever gets hit", 0, "Red", "Gold", "Blue", "Green", "White", "Off");

	// ---- performance ---------------------------------------------------------
	public static final Opt BACKGROUND_FPS = slider(Tab.PERFORMANCE, "backgroundFps", "Background FPS", "Limit while you're in another window", 15, 5, 60, 5, "fps");
	public static final Opt MENU_FPS = slider(Tab.PERFORMANCE, "menuFps", "Menu FPS", "Limit on the home screen", 60, 30, 240, 10, "fps");
	public static final Opt ENTITY_DISTANCE = slider(Tab.PERFORMANCE, "entityDistance", "Entity Distance", "Hide mobs and items past this", 48, 16, 128, 8, "m");
	public static final Opt STAND_DISTANCE = slider(Tab.PERFORMANCE, "standDistance", "Armor Stand Distance", "Holograms and lobby decorations", 32, 8, 96, 4, "m");
	public static final Opt PLAYER_DISTANCE = slider(Tab.PERFORMANCE, "playerDistance", "Player Distance", "Hide players past this", 96, 48, 192, 16, "m");

	// ---- Hypixel -------------------------------------------------------------
	public static final Opt AUTO_GG = toggle(Tab.HYPIXEL, "autoGG", "Auto GG", "Says gg once when a game ends", false);
	public static final Opt INVITE_BOX = toggle(Tab.HYPIXEL, "inviteBox", "Invite Box", "Small box in the corner for party, friend and duel invites", true);
	public static final Opt HIDE_LOBBY = toggle(Tab.HYPIXEL, "hideLobby", "Hide Lobby Messages", "Join and mystery box spam", true);
	public static final Opt HIDE_ADS = toggle(Tab.HYPIXEL, "hideAds", "Hide Store Ads", "Server shop reminders", true);

	public static final Opt HIDE_FRIEND_JOINS = toggle(Tab.HYPIXEL, "hideFriendJoins", "Hide Joined and Left", "Friend and guild messages", false);

	// ---- chat ----------------------------------------------------------------
	public static final Opt CHAT_COMPACT = toggle(Tab.CHAT, "chatCompact", "Stack Repeats", "The same message again becomes (x2)", true);
	public static final Opt CHAT_TIME = toggle(Tab.CHAT, "chatTime", "Timestamps", "Time in front of every message", false);
	public static final Opt CHAT_MENTION = toggle(Tab.CHAT, "chatMention", "Name Sound", "A sound when somebody writes your name", true);

	// ---- cosmetics -----------------------------------------------------------
	public static final Opt COSMETICS = toggle(Tab.LOCKER, "cosmetics", "Cosmetics", "Capes, hats, wings and auras", true);
	public static final Opt OTHERS_COSMETICS = toggle(Tab.LOCKER, "othersCosmetics", "Cosmetics of Others", "Off shows only yours, for more FPS", true);
	public static final Opt COSMETIC_DISTANCE = slider(Tab.LOCKER, "cosmeticDistance", "Cosmetic Distance", "Hide cosmetics of players past this", 32, 8, 64, 4, "m");
	public static final Opt AURAS = choice(Tab.LOCKER, "auras", "Auras", "Particles around players", 0, "Everyone", "Only mine", "Off");

	// ---- file ----------------------------------------------------------------
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("soul-client.json");
	}

	public static void load() {
		Path f = file();
		if (!Files.isRegularFile(f)) {
			return;
		}
		try {
			JsonObject root = GSON.fromJson(new String(Files.readAllBytes(f), StandardCharsets.UTF_8), JsonObject.class);
			for (Opt o : ALL) {
				JsonElement e = root.get(o.id);
				if (e != null && e.isJsonPrimitive()) {
					o.set(e.getAsDouble());
				}
			}
		} catch (Exception e) {
			// A damaged file must never stop the game: play with defaults.
			SoulPvp.LOG.warn("soul-client.json is damaged, using defaults", e);
			ALL.forEach(Opt::reset);
		}
	}

	public static void save() {
		JsonObject root = new JsonObject();
		for (Opt o : ALL) {
			root.addProperty(o.id, o.get());
		}
		Path f = file();
		try {
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling("soul-client.json.tmp");
			Files.write(tmp, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			SoulPvp.LOG.warn("Couldn't save soul-client.json", e);
		}
	}
}
