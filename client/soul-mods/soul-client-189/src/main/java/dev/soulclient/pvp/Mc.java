package dev.soulclient.pvp;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.soulclient.pvp.hud.McData;
import dev.soulclient.pvp.mixin.MinecraftAccessor;
import dev.soulclient.pvp.soul.Doll;
import dev.soulclient.pvp.ui.Draw;
import dev.soulclient.pvp.ui.SoulTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.inventory.SurvivalInventoryScreen;
import net.minecraft.client.gui.screen.menu.AchievementsScreen;
import net.minecraft.client.gui.screen.menu.StatsScreen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.options.VideoOptionsScreen;
import net.minecraft.client.gui.screen.menu.world.OpenToLanScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.ServerList;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.render.texture.SkinImageProcessor;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.effect.StatusEffectInstance;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;

/** Everything menus, the launcher link and Hypixel tools want from the game, in one place. */
public final class Mc {
	private Mc() {
	}

	public static final String VERSION = "1.8.9";
	public static final String ACHIEVEMENTS = "Achievements";

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	// ---- who and where ---------------------------------------------------------

	public static boolean ready() {
		return mc() != null && mc().getSession() != null;
	}

	public static String uuid() {
		return String.valueOf(mc().getSession().getUuid());
	}

	public static String name() {
		return mc().getSession().getUsername();
	}

	public static void playAs(String name, String uuid, String token, boolean microsoft) {
		((MinecraftAccessor) mc()).soul$setSession(new Session(name, uuid, token, microsoft ? "mojang" : "legacy"));
		// Skin of the last account; Minecraft looks the new one up by itself.
		((MinecraftAccessor) mc()).soul$profileProperties().clear();
		skin = null;
		savedSkin = null;
		haveSkin = false;
	}

	public static boolean inGame() {
		return mc().world != null && mc().player != null;
	}

	public static Object world() {
		return mc().world;
	}

	public static float yaw() {
		return mc().player.yaw;
	}

	public static float pitch() {
		return mc().player.pitch;
	}

	public static boolean focused() {
		return Display.isActive();
	}

	public static boolean singleplayer() {
		return mc().isIntegratedServerRunning();
	}

	/** Address of the server, empty in singleplayer. */
	public static String server() {
		ServerListEntry s = mc().getCurrentServerEntry();
		return singleplayer() || s == null || s.ip == null ? "" : s.ip;
	}

	/** Ids of the closest players, without us and without server-made ones. */
	public static Set<String> near(int range, int max) {
		List<PlayerEntity> players = new ArrayList<>();
		for (PlayerEntity p : mc().world.players) {
			// 4: real accounts, 3: offline players. Server NPCs are neither.
			if (p != mc().player && (p.getUuid().version() == 4 || p.getUuid().version() == 3) && p.squaredDistanceTo(mc().player) < range * range) {
				players.add(p);
			}
		}
		if (players.size() > max) {
			players.sort((a, b) -> Double.compare(a.squaredDistanceTo(mc().player), b.squaredDistanceTo(mc().player)));
			players = players.subList(0, max);
		}
		Set<String> out = new HashSet<>();
		for (PlayerEntity p : players) {
			out.add(p.getUuid().toString().replace("-", ""));
		}
		return out;
	}

	/** Title and lines of the scoreboard on the right, top to bottom; empty when there is none. */
	public static List<String> sidebar() {
		List<String> out = new ArrayList<>();
		Scoreboard board = mc().world.getScoreboard();
		ScoreboardObjective o = board.getDisplayObjective(1);
		if (o == null) {
			return out;
		}
		out.add(o.getDisplayName());
		List<ScoreboardScore> scores = new ArrayList<>(board.getScores(o));
		for (int i = scores.size() - 1; i >= 0; i--) {
			String owner = scores.get(i).getOwner();
			if (owner != null && !owner.startsWith("#")) {
				out.add(Team.getMemberDisplayName(board.getTeamOfMember(owner), owner));
			}
		}
		return out;
	}

	// ---- doing things ----------------------------------------------------------

	/** A chat message, or a command when it starts with a slash. */
	public static void say(String text) {
		if (mc().player != null) {
			mc().player.sendChat(text);
		}
	}

	/** On the game's own thread. */
	public static void later(Runnable r) {
		mc().executeTask(r);
	}

	public static void click() {
		mc().getSoundManager().play(SimpleSoundInstance.of(new Identifier("gui.button.press"), 1.0F));
	}

	public static boolean yes() {
		return SoulPvp.YES_KEY.consumeClick();
	}

	public static boolean no() {
		return SoulPvp.NO_KEY.consumeClick();
	}

	public static String yesKey() {
		return GameOptions.getKeyName(SoulPvp.YES_KEY.getKeyCode());
	}

	public static String noKey() {
		return GameOptions.getKeyName(SoulPvp.NO_KEY.getKeyCode());
	}

	// ---- servers ---------------------------------------------------------------

	public static final class Entry {
		public final String name;
		public final String ip;
		/** Picture as base64, or null. */
		public final String icon;
		ServerListEntry own;

		public Entry(String name, String ip, String icon) {
			this.name = name;
			this.ip = ip;
			this.icon = icon;
			own = new ServerListEntry(name, ip, false);
		}
	}

	public static List<Entry> savedServers() {
		List<Entry> out = new ArrayList<>();
		ServerList saved = new ServerList(mc());
		for (int i = 0; i < saved.size(); i++) {
			ServerListEntry s = saved.get(i);
			Entry e = new Entry(s.name, s.ip, s.getIcon());
			e.own = s;
			out.add(e);
		}
		return out;
	}

	public static void connect(Screen parent, Entry e) {
		open(new ConnectScreen(parent, mc(), e.own));
	}

	/** Leaves the current game and joins a friend. */
	public static void join(String address) {
		if (mc().world != null) {
			mc().world.disconnect();
			mc().setWorld(null);
		}
		connect(new SoulTitleScreen(), new Entry("Friend", address, null));
	}

	public static void leave() {
		boolean single = singleplayer();
		mc().world.disconnect();
		mc().setWorld(null);
		open(single ? new TitleScreen() : new MultiplayerScreen(new TitleScreen()));
	}

	public static void quit() {
		mc().stop();
	}

	// ---- Minecraft's own screens -----------------------------------------------

	public static void open(Screen s) {
		mc().openScreen(s);
		if (mc().screen == null) {
			mc().lockMouse();
		}
	}

	public static Screen worlds(Screen parent) {
		return new SelectWorldScreen(parent);
	}

	public static Screen servers(Screen parent) {
		return new MultiplayerScreen(parent);
	}

	public static Screen options(Screen parent) {
		return new OptionsScreen(parent, mc().options);
	}

	public static Screen videoOptions(Screen parent) {
		return new VideoOptionsScreen(parent, mc().options);
	}

	public static Screen achievements(Screen parent) {
		return new AchievementsScreen(parent, mc().player.getStats());
	}

	public static Screen statistics(Screen parent) {
		return new StatsScreen(parent, mc().player.getStats());
	}

	public static Screen lan(Screen parent) {
		return new OpenToLanScreen(parent);
	}

	public static boolean canOpenToLan() {
		return mc().isSingleplayer() && !mc().getServer().isPublished();
	}

	// ---- window ----------------------------------------------------------------

	public static int width() {
		return mc().width;
	}

	public static int height() {
		return mc().height;
	}

	/** In window pixels, from the top left. */
	public static float mouseX() {
		return Mouse.getX();
	}

	public static float mouseY() {
		return mc().height - Mouse.getY() - 1;
	}

	public static boolean mouseDown() {
		return Mouse.isButtonDown(0);
	}

	public static float guiScale() {
		return new Window(mc()).getScale();
	}

	// ---- drawing things of the game ----------------------------------------------

	private static boolean noDoll;

	/** Our own player, standing on (x, y). False when it can't be drawn. */
	public static boolean drawMe(float x, float y, float size) {
		if (noDoll && !inGame()) {
			return false;
		}
		GlStateManager.enableDepthTest();
		GlStateManager.color4f(1, 1, 1, 1);
		try {
			mc().getEntityRenderDispatcher().options = mc().options; // unset until the first world
			SurvivalInventoryScreen.renderEntity(Math.round(x), Math.round(y), Math.round(size), 0, 0, inGame() ? mc().player : Doll.get());
		} catch (RuntimeException e) {
			if (inGame()) {
				throw e;
			}
			noDoll = true; // never lose the home screen over a picture
			SoulPvp.LOG.warn("Couldn't draw the character", e);
		}
		GlStateManager.disableDepthTest();
		GlStateManager.disableLighting();
		return !noDoll;
	}

	/** Worn armor, 0 is the helmet. False when there is none. */
	public static boolean armorItem(int slot, int x, int y) {
		return mc().player != null && item(McData.armor(slot), x, y);
	}

	public static boolean item(ItemStack s, int x, int y) {
		if (s == null) {
			return false;
		}
		Lighting.turnOnGui();
		GlStateManager.enableDepthTest();
		GlStateManager.enableRescaleNormal();
		mc().getItemRenderer().renderGuiItem(s, x, y);
		GlStateManager.disableRescaleNormal();
		Lighting.turnOff();
		GlStateManager.disableDepthTest();
		GlStateManager.color4f(1, 1, 1, 1);
		return true;
	}

	/** Our item in hand, or null. */
	public static ItemStack held() {
		return mc().player.inventory.getSelectedItem();
	}

	/** How many of this item we carry. */
	public static int count(Item item) {
		return count(item, -1);
	}

	/** The same for blocks and other things that stack; -1 for the rest. */
	public static int countSame(ItemStack s) {
		return s.getItem() instanceof BlockItem || s.getMaxSize() > 1 ? count(s.getItem(), s.getMetadata()) : -1;
	}

	private static int count(Item item, int meta) {
		int n = 0;
		for (ItemStack s : mc().player.inventory.items) {
			if (s != null && s.getItem() == item && (meta < 0 || s.getMetadata() == meta)) {
				n += s.size;
			}
		}
		return n;
	}

	private static final String[] ROMAN = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};

	/** Name, time left and color of every effect on us. */
	public static List<String[]> effects() {
		List<String[]> out = new ArrayList<>();
		for (StatusEffectInstance e : mc().player.getStatusEffects()) {
			StatusEffect type = StatusEffect.BY_ID[e.getId()];
			if (type == null) {
				continue;
			}
			int amp = e.getAmplifier();
			String level = amp >= 0 && amp < ROMAN.length ? ROMAN[amp] : " " + (amp + 1);
			out.add(new String[]{I18n.translate(e.getName()) + level, StatusEffect.getDurationString(e), String.valueOf(0xFF000000 | type.getPotionColor())});
		}
		return out;
	}

	private static Identifier skin;
	private static boolean slim;

	/** Our skin, the default one until it is loaded. */
	public static Identifier skin() {
		if (skin == null) {
			loadSkin();
		}
		return skin;
	}

	public static boolean slim() {
		return slim;
	}

	/** Whether that is our real one and not Steve or Alex. */
	public static boolean haveSkin() {
		return haveSkin;
	}

	private static boolean haveSkin;
	private static String savedSkin;

	/** The launcher keeps our last skin on the PC: it shows at once, and without internet. Any thread. */
	public static synchronized void savedSkin(String file, boolean slimArms) {
		if (file.equals(savedSkin)) {
			return;
		}
		savedSkin = file;
		try {
			// The same clean-up Minecraft does with a downloaded skin.
			BufferedImage picture = new SkinImageProcessor().process(ImageIO.read(new File(file)));
			mc().executeTask(() -> {
				skin();
				if (haveSkin || !file.equals(savedSkin)) {
					return; // Mojang's answer was faster
				}
				Identifier id = new Identifier("soulclient", "skins/own");
				mc().getTextureManager().register(id, new DynamicTexture(picture));
				skin = id;
				slim = slimArms;
				haveSkin = true;
			});
		} catch (IOException | RuntimeException e) {
			SoulPvp.LOG.warn("Couldn't read the saved skin", e);
		}
	}

	/** Face of the account that is playing. */
	public static void head(float x, float y, float size, int color) {
		mc().getTextureManager().bind(skin());
		int id = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
		// Skins are 64x64 or the old 64x32; the head is 8 pixels at (8,8) in both.
		float vs = 64f / Math.max(32, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) * 64
				/ Math.max(1, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH)));
		float f = 0.125f;
		Draw.image(id, x, y, size, size, f, f * vs, f * 2, f * 2 * vs, color);
		Draw.image(id, x, y, size, size, f * 5, f * vs, f * 6, f * 2 * vs, color);
	}

	private static void loadSkin() {
		GameProfile profile = mc().getSession().getProfile();
		UUID id = profile.getId() == null ? new UUID(0, 0) : profile.getId();
		skin = DefaultSkinUtils.getDefaultSkin(id);
		slim = DefaultSkinUtils.getDefaultModelType(id).equals("slim");
		if (mc().getSession().getAccessToken().length() < 32) {
			return; // offline account: no skin to look up
		}
		Thread t = new Thread(() -> {
			try {
				GameProfile full = mc().getSessionService().fillProfileProperties(profile, false);
				mc().executeTask(() -> mc().getSkinManager().register(full, (type, location, texture) -> {
					if (type == MinecraftProfileTexture.Type.SKIN && profile.getName().equals(name())) {
						skin = location;
						slim = "slim".equals(texture.getMetadata("model"));
						haveSkin = true;
					}
				}, false));
			} catch (Throwable e) {
				SoulPvp.LOG.debug("No skin for the home screen", e);
			}
		}, "Soul skin");
		t.setDaemon(true);
		t.start();
	}
}
