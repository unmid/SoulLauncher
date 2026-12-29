package dev.soulclient.pvp.ui;

import dev.soulclient.hud.core.HudModule;
import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.Presets;
import dev.soulclient.pvp.soul.Item;
import dev.soulclient.pvp.soul.Link;
import dev.soulclient.pvp.soul.Look;
import dev.soulclient.pvp.soul.Motion;
import dev.soulclient.pvp.soul.Wear;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;

/** The Soul menu (Right Shift): every module and setting, one per row. */
public final class SoulMenuScreen extends SoulScreen {
	private static final String[] TABS = {"HUD", "PvP", "Visual", "Performance", "Hypixel", "Chat", "Locker"};
	private static final Cfg.Tab[] TAB_OPTS = {null, Cfg.Tab.PVP, Cfg.Tab.VISUAL, Cfg.Tab.PERFORMANCE, Cfg.Tab.HYPIXEL, Cfg.Tab.CHAT, Cfg.Tab.LOCKER};
	private static final Icons[] TAB_ICONS = {Icons.LAYOUT, Icons.SWORD, Icons.EYE, Icons.GAUGE, Icons.TROPHY, Icons.CHAT, Icons.SHIRT};
	private static final float TILE = 32;
	private static final float GAP = 6;
	private static final float CARD = 78;
	private static final float SIDE = 104;
	private static final int PICTURE_COLS = 12;
	private static final int LOCKER = 6;
	private static int tab;
	/** Slot shown in the Locker; SLOTS.length is its settings. */
	private static int slot;

	private final Screen parent;
	private final List<Row> rows = new ArrayList<>();
	private float px;
	private float py;
	private float pw;
	private float ph;
	private float scroll;
	private float scrollTo;
	private Row dragging;
	private Link.State shown;
	private float previewSize = 70;
	/** Description of the tile under the mouse. */
	private String hint = "";
	private float hinted;

	public SoulMenuScreen(Screen parent) {
		this.parent = parent;
	}

	/** Something to click: a tile, or a picture card in the Locker. */
	private abstract class Row {
		final String title;
		final String desc;
		float x;
		float y;
		float cw;
		float ch = TILE;
		float hover;
		float knob = -1;

		Row(String title, String desc) {
			this.title = title;
			this.desc = desc;
		}

		boolean over() {
			return mx >= x && mx < x + cw && my >= y - scroll && my < y - scroll + ch && my >= bodyTop() && my < bodyEnd();
		}

		/** Lit up in gold. */
		boolean on() {
			return false;
		}

		void render(float a) {
			float top = y - scroll;
			hover = ease(hover, over() ? 1 : 0);
			knob = knob < 0 ? (on() ? 1 : 0) : ease(knob, on() ? 1 : 0);
			Draw.round(x, top, cw, ch, 5, Draw.alpha(Draw.mix(Theme.TILE, Theme.TILE_HOVER, hover), a));
			// The icon lights up when the thing is on.
			Draw.round(x + 6, top + 6, 20, 20, 4, Draw.alpha(Draw.mix(0xFF2B292D, Theme.GOLD, knob), a));
			icon(title).draw(x + 16, top + 16, 11, Draw.alpha(Draw.mix(0xFFB9B5AE, Theme.INK, knob), a));
			face(a, x + 33, top);
			if (over()) {
				hint = desc;
			}
		}

		/** Everything right of the icon. */
		abstract void face(float a, float left, float top);

		abstract void press(int button);

		void drag() {
		}

		/** Title with what is chosen below it. */
		void lines(String value, float a, float left, float top) {
			float room = x + cw - left - 8;
			Fonts.left(Fonts.fit(title, room, 8, Fonts.MEDIUM), left, top + 11.5f, 8, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
			Fonts.left(Fonts.fit(value, room, 7, Fonts.MEDIUM), left, top + 21.5f, 7, Fonts.MEDIUM, Draw.alpha(Draw.mix(Theme.DIM, Theme.GOLD, Math.max(hover, knob)), a));
		}

		void switched(float a, float left, float top) {
			Fonts.left(Fonts.fit(title, cw - 66, 8, Fonts.MEDIUM), left, top + 16, 8, Fonts.MEDIUM, Draw.alpha(Draw.mix(0xFFC9C6C1, Theme.TEXT, knob), a));
			float sx = x + cw - 28;
			Draw.round(sx, top + 11, 20, 10, 5, Draw.alpha(Draw.mix(Theme.TRACK, Theme.GOLD, knob), a));
			Draw.circle(sx + 5 + knob * 10, top + 16, 3.6f, Draw.alpha(Draw.mix(Theme.DIM, 0xFFFFFFFF, knob), a));
		}
	}

	private final class ModuleRow extends Row {
		final HudModule m;

		ModuleRow(HudModule m) {
			super(m.name, m.description);
			this.m = m;
		}

		boolean on() {
			return m.enabled;
		}

		void face(float a, float left, float top) {
			switched(a, left, top);
		}

		void press(int button) {
			SoulHudApi.toggleModule(m.id);
		}
	}

	private final class OptRow extends Row {
		final Cfg.Opt o;
		float slide = -1;

		OptRow(Cfg.Opt o) {
			super(o.name, o.desc);
			this.o = o;
		}

		boolean on() {
			return o.isSwitch() && o.on();
		}

		void face(float a, float left, float top) {
			if (o.isSwitch()) {
				switched(a, left, top);
				return;
			}
			if (o.choices != null) {
				lines(o.choice(), a, left, top);
				return;
			}
			String value = number(o.get()) + (o.unit.equals("x") ? "" : " ") + o.unit;
			float vw = Fonts.width(value, 7.5f, Fonts.SEMI);
			Fonts.left(Fonts.fit(title, cw - 47 - vw, 8, Fonts.MEDIUM), left, top + 11.5f, 8, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
			Fonts.right(value, x + cw - 8, top + 11.5f, 7.5f, Fonts.SEMI, Draw.alpha(Theme.GOLD, a));
			float t = (float) ((o.get() - o.min) / (o.max - o.min));
			slide = slide < 0 ? t : ease(slide, t);
			float sw = cw - 42;
			Draw.round(left, top + 21, sw, 3, 1.5f, Draw.alpha(Theme.TRACK, a));
			Draw.round(left, top + 21, Math.max(3, sw * slide), 3, 1.5f, Draw.alpha(Theme.GOLD, a));
			Draw.circle(left + sw * slide, top + 22.5f, 3.2f + hover * 0.7f, Draw.alpha(Theme.TEXT, a));
		}

		void press(int button) {
			if (o.isSwitch() || o.choices != null) {
				o.cycle(button == 1 ? -1 : 1);
				Cfg.save();
			} else if (mx >= x + 28) {
				dragging = this;
				drag();
			}
		}

		@Override
		void drag() {
			o.set(o.min + (mx - x - 33) / (cw - 42) * (o.max - o.min));
		}
	}

	private final class ActionRow extends Row {
		final java.util.function.Supplier<String> value;
		final Runnable action;

		ActionRow(String title, String desc, java.util.function.Supplier<String> value, Runnable action) {
			super(title, desc);
			this.value = value;
			this.action = action;
		}

		boolean on() {
			return value.get().equals("Active") || value.get().equals("On");
		}

		void face(float a, float left, float top) {
			lines(value.get(), a, left, top);
		}

		void press(int button) {
			action.run();
		}
	}

	/** One cosmetic: click to wear it, click again to take it off. */
	private final class ItemRow extends Row {
		final Item item;
		/** Clicked once on the price. */
		long sure;

		ItemRow(Item item) {
			super(item.name, "");
			this.item = item;
			ch = CARD;
		}

		@Override
		void render(float a) {
			Link.State s = Link.state();
			float top = y - scroll;
			boolean worn = s.look.get(item.slot) == item;
			boolean owned = item.official() || s.unlocked.contains(item.id);
			int color = Theme.rarity(item.rarity);
			hover = ease(hover, over() ? 1 : 0);
			Draw.round(x, top, cw, ch, 5, Draw.alpha(Draw.mix(Theme.TILE, Theme.TILE_HOVER, hover), a));
			// The color of its rarity shines up from below.
			Draw.gradient(x + 1, top + ch * 0.45f, cw - 2, ch * 0.55f - 2, Draw.alpha(color, 0), Draw.alpha(color, a * (0.14f + 0.14f * hover)), true);
			Draw.round(x + 5, top + ch - 2, cw - 10, 1.5f, 0.7f, Draw.alpha(color, a));
			if (worn) {
				Draw.ring(x, top, cw, ch, 5, 1, Draw.alpha(Theme.GOLD, a));
			}
			picture(item, x + cw / 2, top + 31, 52 + 4 * hover, owned || hover > 0.5f ? a : a * 0.8f);
			String v = worn ? "Wearing" : owned ? "Wear" : item.wheel ? "Wheel" : confirming() ? "Buy?" : Integer.toString(item.price);
			float vw = Fonts.width(v, 7, Fonts.SEMI);
			boolean price = v.equals(Integer.toString(item.price));
			float cx = x + cw / 2 + (price ? 5 : 0);
			if (price) {
				coin(cx - vw / 2 - 6, top + ch - 12, 3.4f, s.coins >= item.price ? a : a * 0.55f);
			}
			Fonts.center(v, cx, top + ch - 12, 7, Fonts.SEMI, Draw.alpha(worn || confirming() ? Theme.GOLD : price && s.coins < item.price ? Theme.DIM : Theme.TEXT, a));
		}

		void face(float a, float left, float top) {
		}

		void press(int button) {
			Link.State s = Link.state();
			if (item.official()) {
				if (s.look.cape == item) {
					Link.act("official");
				} else {
					Link.act("official", "id", item.id);
				}
			} else if (s.look.get(item.slot) == item) {
				Link.act("equip", "slot", item.slot);
			} else if (s.unlocked.contains(item.id)) {
				Link.act("equip", "slot", item.slot, "id", item.id);
			} else if (!item.wheel && s.coins >= item.price) {
				if (confirming()) {
					Link.act("buy", "id", item.id);
					sure = 0;
				} else {
					sure = System.currentTimeMillis();
				}
			}
		}

		private boolean confirming() {
			return System.currentTimeMillis() - sure < 3000;
		}
	}

	/** Any cosmetic from the shared picture sheet, square. */
	static void picture(Item item, float cx, float cy, float size, float a) {
		if (item.official()) {
			// The front of the cape, in the size of the other cards.
			int tex = Wear.capeTexture(item);
			if (tex != 0) {
				float pw = size * 76 / 128;
				float ph = size * 122 / 128;
				Draw.image(tex, cx - pw / 2, cy - ph / 2, pw, ph, 1 / 22f, 1 / 17f, 11 / 22f, 1, Draw.alpha(0xFFFFFFFF, a));
			}
			return;
		}
		int film = item.slot.equals("cape") ? Wear.film(item) : 0;
		if (film != 0) {
			// Moving capes play right here, in the place of the still picture.
			float pw = size * 76 / 128;
			float ph = size * 122 / 128;
			float v = (float) Motion.frame(item) / item.frames;
			Draw.image(film, cx - pw / 2, cy - ph / 2, pw, ph, 0, v, 1, v + 1f / item.frames, Draw.alpha(0xFFFFFFFF, a));
			return;
		}
		int n = Item.all().size();
		int lines = (n + PICTURE_COLS - 1) / PICTURE_COLS;
		float u = (float) (item.picture % PICTURE_COLS) / PICTURE_COLS;
		float v = (float) (item.picture / PICTURE_COLS) / lines;
		Draw.image(Draw.file("/assets/soulclient/cosmetics/pictures.png"), cx - size / 2, cy - size / 2, size, size, u, v, u + 1f / PICTURE_COLS, v + 1f / lines, Draw.alpha(0xFFFFFFFF, a));
	}

	static void coin(float cx, float cy, float r, float a) {
		Draw.circle(cx, cy, r, Draw.alpha(0xFFB27F1C, a));
		Draw.circle(cx, cy, r * 0.72f, Draw.alpha(0xFFFFD773, a));
	}

	private static Icons icon(String title) {
		String t = title.toLowerCase();
		String[] words = {"fps", "speed", "sprint", "sneak", "ping", "cps", "mouse", "coord", "distance", "key", "armor", "potion", "clock", "time", "combo", "reach", "crosshair", "zoom", "aim",
				"held", "bed wars", "game", "server", "hypixel", "quick", "gg", "session", "memory", "scoreboard", "bright", "weather", "fire", "block", "outline", "name", "chat", "message", "stack", "ads", "joined",
				"cosmetic", "aura", "animation", "video", "accent", "watermark", "background", "font", "home", "color", "blur", "physics", "invite"};
		Icons[] icons = {Icons.GAUGE, Icons.RUN, Icons.RUN, Icons.RUN, Icons.CHART, Icons.MOUSE, Icons.MOUSE, Icons.PIN, Icons.EYE, Icons.KEYS, Icons.SHIELD, Icons.POTION, Icons.CLOCK, Icons.CLOCK, Icons.SWORD, Icons.AIM, Icons.AIM, Icons.EYE, Icons.AIM,
				Icons.SWORD, Icons.CUBE, Icons.TROPHY, Icons.GLOBE, Icons.TROPHY, Icons.PLAY, Icons.CHAT, Icons.TROPHY, Icons.CHART, Icons.LAYOUT, Icons.SUN, Icons.SUN, Icons.SOUL, Icons.CUBE, Icons.CUBE, Icons.PEOPLE, Icons.CHAT, Icons.CHAT, Icons.CHAT, Icons.CHAT, Icons.PEOPLE,
				Icons.SHIRT, Icons.SOUL, Icons.SWORD, Icons.GEAR, Icons.SUN, Icons.SOUL, Icons.LAYOUT, Icons.LAYOUT, Icons.PLAY, Icons.SUN, Icons.EYE, Icons.CUBE, Icons.PEOPLE};
		for (int i = 0; i < words.length; i++) {
			if (t.contains(words[i])) {
				return icons[i];
			}
		}
		return Icons.BOLT;
	}

	private static String title(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private void locker() {
		if (slot == Item.SLOTS.length) {
			options();
			return;
		}
		if (slot == 0) {
			for (Item i : shown.capes) {
				rows.add(new ItemRow(i));
			}
		}
		if (shown.on || rows.isEmpty() && linked()) {
			for (Item i : Item.in(Item.SLOTS[slot])) {
				rows.add(new ItemRow(i));
			}
		}
	}

	private Row note(String title, String desc) {
		return new ActionRow(title, desc, () -> "", () -> { });
	}

	/** Explains what is missing when the launcher side isn't ready. */
	private boolean linked() {
		if (shown.on) {
			return true;
		}
		rows.add(Link.connected() ? note("Soul Online is off", "Turn it on in Soul Launcher, on the Locker page")
				: note("Not connected", "Start the game from Soul Launcher 1.2.0 or newer"));
		return false;
	}

	private void options() {
		for (Cfg.Opt o : Cfg.ALL) {
			if (o.tab == TAB_OPTS[tab]) {
				rows.add(new OptRow(o));
			}
		}
	}

	private static String number(double v) {
		return v == Math.rint(v) ? Integer.toString((int) v) : Double.toString(v);
	}

	private float bodyTop() {
		return py + 40;
	}

	private float bodyEnd() {
		return py + ph - 22;
	}

	@Override
	protected void layout() {
		pw = Math.min(w - 30, 580);
		ph = Math.min(h - 28, 318);
		px = (w - pw) / 2;
		py = (h - ph) / 2;
		rows.clear();
		shown = Link.state();
		if (tab == LOCKER) {
			locker();
		} else if (tab == 0) {
			for (HudModule m : SoulHudApi.modules()) {
				rows.add(new ModuleRow(m));
			}
			rows.add(new ActionRow("Accent", "Label color of the HUD", SoulHudApi::accentName, SoulHudApi::cycleAccent));
			rows.add(new ActionRow("Backgrounds", "Dark boxes behind modules", () -> SoulHudApi.background() ? "On" : "Off", SoulHudApi::toggleBackground));
		} else {
			if (tab == 3) {
				for (Presets p : Presets.values()) {
					rows.add(new ActionRow(p.title, p.desc, () -> p.active() ? "Active" : "Apply", p::apply));
				}
				rows.add(new ActionRow("Video Settings", "All renderer options", () -> "Open", () -> Mc.open(Mc.videoOptions(this))));
			}
			options();
			if (tab == 4) {
				rows.add(new ActionRow("Quick Play", "Jump into a game (key: G)", () -> "Open", () -> Mc.open(new QuickPlayScreen(this))));
			}
		}
		// Tiles in two columns; picture cards as many as fit.
		float left = px + SIDE + 14;
		float room = pw - SIDE - 28 - (previewing() ? preview() + 10 : 0);
		boolean cards = !rows.isEmpty() && rows.get(0) instanceof ItemRow;
		int cols = cards ? Math.max(2, (int) (room / 66)) : 2;
		for (int i = 0; i < rows.size(); i++) {
			Row c = rows.get(i);
			c.cw = (room - (cols - 1) * GAP) / cols;
			c.x = left + i % cols * (c.cw + GAP);
			c.y = bodyTop() + i / cols * (c.ch + GAP);
		}
		scrollTo = Math.min(scrollTo, maxScroll());
	}

	private float maxScroll() {
		if (rows.isEmpty()) {
			return 0;
		}
		Row last = rows.get(rows.size() - 1);
		return Math.max(0, last.y + last.ch - bodyEnd());
	}

	@Override
	protected void paint(float a) {
		if (!Mc.inGame()) {
			SoulTitleScreen.wallpaper(w, h, 0, 0);
		}
		Draw.rect(0, 0, w, h, Draw.alpha(0x8C000000, a));
		scroll = ease(scroll, scrollTo);
		if (tab == LOCKER && shown != Link.state()) {
			start(); // an item was put on or bought
		}
		String before = hint;
		hint = "";

		Draw.shadow(px, py, pw, ph, 8, 14, Math.round(120 * a));
		Draw.round(px, py, pw, ph, 8, Draw.alpha(Theme.PANEL, a));
		Draw.round(px, py, SIDE, ph, 8, Draw.alpha(0xFF0D0C0E, a));
		Draw.rect(px + SIDE - 8, py, 8, ph, Draw.alpha(Theme.PANEL, a));
		Draw.image(Draw.file("/assets/soulclient/icon.png"), px + 12, py + 10, 20, 20, 0, 0, 1, 1, Draw.alpha(0xFFFFFFFF, a));
		Fonts.left("Soul", px + 38, py + 20, 11, Fonts.SEMI, Draw.alpha(Theme.TEXT, a));
		for (int i = 0; i < TABS.length; i++) {
			boolean on = i == tab;
			glow[i] = ease(glow[i], on ? 1 : overTab(i) ? 0.25f : 0);
			Draw.round(px + 7, tabY(i), SIDE - 22, 22, 5, Draw.alpha(on ? Theme.GOLD : 0xFFFFFFFF, a * (on ? glow[i] : glow[i] * 0.35f)));
			int c = Draw.alpha(on ? Theme.INK : overTab(i) ? Theme.TEXT : Theme.DIM, a);
			TAB_ICONS[i].draw(px + 18, tabY(i) + 11, 11, c);
			Fonts.left(TABS[i], px + 29, tabY(i) + 11, 8, on ? Fonts.SEMI : Fonts.MEDIUM, c);
		}
		int edit = Draw.alpha(overEdit() ? Theme.GOLD : Theme.DIM, a);
		Icons.LAYOUT.draw(px + 18, py + ph - 17, 11, edit);
		Fonts.left("Edit HUD", px + 29, py + ph - 17, 8, Fonts.MEDIUM, edit);
		if (tab == LOCKER) {
			for (int i = 0; i <= Item.SLOTS.length; i++) {
				Fonts.left(slotName(i), slotX(i), py + 20, 8, Fonts.MEDIUM, Draw.alpha(i == slot || overSlot(i) ? Theme.TEXT : Theme.DIM, a));
				if (i == slot) {
					Draw.round(slotX(i), py + 28, Fonts.width(slotName(i), 8, Fonts.MEDIUM), 2, 1, Draw.alpha(Theme.GOLD, a));
				}
			}
			if (Link.state().on) {
				String coins = Integer.toString(Link.state().coins);
				float cw = Fonts.width(coins, 9, Fonts.SEMI);
				float room = px + pw - 14 - slotX(Item.SLOTS.length + 1);
				float words = Fonts.width("Soul Coins", 7, Fonts.MEDIUM) + 5;
				if (room < cw + 26 + words) {
					words = 0;
				}
				float x = px + pw - 14 - cw - 26 - words;
				Draw.round(x, py + 10, cw + 26 + words, 19, 9.5f, Draw.alpha(0x26EDB94A, a));
				coin(x + 11, py + 19.5f, 5, a);
				Fonts.left(coins, x + 19, py + 19.5f, 9, Fonts.SEMI, Draw.alpha(Theme.GOLD, a));
				if (words > 0) {
					Fonts.left("Soul Coins", x + 24 + cw, py + 19.5f, 7, Fonts.MEDIUM, Draw.alpha(0xFFE0E0E0, a));
				}
				if (mx >= x && mx < px + pw - 14 && my >= py + 10 && my < py + 29) {
					hint = "You get 10 Soul Coins for every hour you play";
				}
			}
		} else {
			Fonts.left(TABS[tab], px + SIDE + 14, py + 20, 12, Fonts.SEMI, Draw.alpha(Theme.TEXT, a));
		}

		if (dragging != null) {
			dragging.drag();
		}
		Draw.clip(px + SIDE + 1, bodyTop() - 2, pw - SIDE - 2, bodyEnd() - bodyTop() + 4);
		for (Row c : rows) {
			if (c.y - scroll < bodyEnd() && c.y - scroll + c.ch > bodyTop() - 2) {
				c.render(a);
			}
		}
		Draw.unclip();
		hinted = ease(hinted, hint.isEmpty() ? 0 : 1);
		Fonts.left(hint.isEmpty() ? before : hint, px + SIDE + 14, py + ph - 11, 7, Fonts.MEDIUM, Draw.alpha(Theme.DIM, a * hinted));
		if (hint.isEmpty() && hinted > 0.05f) {
			hint = before; // fades out
		}
		if (previewing()) {
			preview(a);
		}
		float max = maxScroll();
		if (max > 0) {
			float view = bodyEnd() - bodyTop();
			float bar = view * view / (view + max);
			Draw.round(px + pw - 7, bodyTop() + (view - bar) * scroll / max, 2, bar, 1, Draw.alpha(0x59FFFFFF, a));
		}
	}

	private static String slotName(int i) {
		return i < Item.SLOTS.length ? Item.SLOT_NAMES[i] : "Settings";
	}

	private float slotX(int i) {
		float x = px + SIDE + 14;
		for (int k = 0; k < i; k++) {
			x += Fonts.width(slotName(k), 8, Fonts.MEDIUM) + 11;
		}
		return x;
	}

	private boolean overSlot(int i) {
		return tab == LOCKER && my >= py + 10 && my < py + 31 && mx >= slotX(i) - 5 && mx < slotX(i + 1) - 5;
	}

	private final float[] glow = new float[TABS.length];
	private int stage = 0xFF8A8A8E;

	private boolean previewing() {
		return tab == LOCKER && slot < Item.SLOTS.length && (Link.state().on || slot == 0 && !Link.state().capes.isEmpty());
	}

	/** Width taken by the preview, less on small windows. */
	private float preview() {
		return Math.min(158, pw * 0.27f);
	}

	/** Our own player on the right, wearing the item under the mouse. */
	private void preview(float a) {
		Item over = null;
		for (Row r : rows) {
			if (r instanceof ItemRow && r.over()) {
				over = ((ItemRow) r).item;
			}
		}
		Look worn = Link.state().look;
		Look look = over == null ? worn : worn.with(over);
		Item about = over != null ? over : worn.get(Item.SLOTS[slot]);
		int color = about == null ? 0xFF8A8A8E : Theme.rarity(about.rarity);
		float w = preview();
		float x = px + pw - 14 - w;
		float y = bodyTop();
		float all = bodyEnd() - y;
		float h = all - 42;
		stage = Draw.mix(stage, color, Math.min(1, dt * 8));
		// A small stage, lit in the color of the rarity.
		Draw.round(x, y, w, all, 6, Draw.alpha(Theme.TILE, a));
		Draw.gradient(x + 1, y + h * 0.35f, w - 2, h * 0.65f, Draw.alpha(stage, 0), Draw.alpha(stage, a * 0.3f), true);
		Draw.rect(x, y + h, w, 1, Draw.alpha(stage, a));
		if (about != null) {
			Fonts.center(Fonts.fit(about.name, w - 12, 9, Fonts.SEMI), x + w / 2, y + h + 14, 9, Fonts.SEMI, Draw.alpha(Theme.TEXT, a));
			Fonts.center(status(about), x + w / 2, y + h + 28, 7, Fonts.MEDIUM, Draw.alpha(stage, a));
		}
		// Wings and auras need room to the sides; otherwise the player fills the frame.
		boolean wide = look.wings() || look.aura != null;
		previewSize = ease(previewSize, Math.min(w / (wide ? 2.2f : 1.4f), h / 2.55f));
		float cx = x + w / 2;
		float feet = y + h / 2 + previewSize * 0.98f;
		Draw.round(cx - 26, feet - 3, 52, 7, 3.5f, Draw.alpha(0x59000000, a));
		if (look.badge != null) {
			Draw.image(Wear.badgeSheet(), cx - 7, y + 8, 14, 14, Motion.badgeU(look.badge, 0), 0, Motion.badgeU(look.badge, 1), 1, Draw.alpha(0xFFFFFFFF, a));
		}
		Draw.clip(x, y, w, h);
		Look.preview = look;
		Look.turn = Item.SLOTS[slot].equals("hat") || Item.SLOTS[slot].equals("face") ? 25 + 20 * (float) Math.sin(System.currentTimeMillis() / 900.0) : 180 + 35 * (float) Math.sin(System.currentTimeMillis() / 900.0);
		Mc.drawMe(cx, feet, previewSize);
		Look.preview = null;
		Draw.unclip();
	}

	private String status(Item i) {
		Link.State s = Link.state();
		if (i.official()) {
			return s.look.cape == i ? "Everybody sees it" : i.active ? "Others see it already" : "Everybody can see it";
		}
		if (s.look.cape == i) {
			return "Soul players see it";
		}
		if (s.unlocked.contains(i.id) || i.wheel) {
			return title(i.rarity) + (i.wheel && !s.unlocked.contains(i.id) ? " \u00b7 Daily wheel" : "");
		}
		return s.coins >= i.price ? "Click twice to buy" : i.price - s.coins + " more coins";
	}

	private float tabY(int i) {
		return py + 42 + i * 25;
	}

	private boolean overTab(int i) {
		return mx >= px && mx < px + SIDE && my >= tabY(i) && my < tabY(i) + 24;
	}

	private boolean overEdit() {
		return mx >= px && mx < px + SIDE && my >= py + ph - 28 && my < py + ph - 10;
	}

	@Override
	void pressed(int button) {
		super.pressed(button);
		if (button > 1) {
			return;
		}
		for (int i = 0; i < TABS.length; i++) {
			if (overTab(i)) {
				click();
				show(i);
				return;
			}
		}
		for (int i = 0; i <= Item.SLOTS.length; i++) {
			if (overSlot(i)) {
				click();
				slot = i;
				show(LOCKER);
				return;
			}
		}
		if (overEdit()) {
			click();
			Mc.open(new HudEditScreen(this));
			return;
		}
		for (Row c : rows) {
			if (c.over()) {
				click();
				c.press(button);
				return;
			}
		}
	}

	/** Straight to the Locker. */
	static SoulMenuScreen locker(Screen parent) {
		tab = LOCKER;
		return new SoulMenuScreen(parent);
	}

	public void show(int i) {
		tab = i;
		scroll = 0;
		scrollTo = 0;
		start();
	}

	@Override
	void released() {
		if (dragging != null) {
			dragging = null;
			Cfg.save();
		}
	}

	@Override
	void wheel(float up) {
		scrollTo = Math.max(0, Math.min(maxScroll(), scrollTo - Math.signum(up) * (TILE + GAP)));
	}

	@Override
	void typed(char chr, int key) {
		if (key == ESC || key == MENU) {
			Mc.open(parent);
		}
	}

	@Override
	void gone() {
		Cfg.save();
	}

	@Override
	boolean pauses() {
		return false;
	}
}
