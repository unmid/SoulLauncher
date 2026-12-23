package dev.soulclient.pvp.ui;

import dev.soulclient.hud.core.HudModule;
import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Presets;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.options.VideoOptionsScreen;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/** The Soul menu (Right Shift): every module and setting, one per row. */
public final class SoulMenuScreen extends SoulScreen {
	private static final String[] TABS = {"HUD", "PvP", "Visual", "Performance", "Hypixel"};
	private static final Cfg.Tab[] TAB_OPTS = {null, Cfg.Tab.PVP, Cfg.Tab.VISUAL, Cfg.Tab.PERFORMANCE, Cfg.Tab.HYPIXEL};
	private static final float ROW = 30;
	private static final float SIDE = 92;
	private static final float SLIDER = 84;
	private static int tab;

	private final Screen parent;
	private final List<Row> rows = new ArrayList<>();
	private float px;
	private float py;
	private float pw;
	private float ph;
	private float scroll;
	private float scrollTo;
	private Row dragging;

	public SoulMenuScreen(Screen parent) {
		this.parent = parent;
	}

	private abstract class Row {
		final String title;
		final String desc;
		float x;
		float y;
		float cw;
		float hover;
		float knob = -1;

		Row(String title, String desc) {
			this.title = title;
			this.desc = desc;
		}

		boolean over() {
			return mx >= x && mx < x + cw && my >= y - scroll && my < y - scroll + ROW && my >= bodyTop() && my < py + ph - 8;
		}

		void render(float a) {
			float top = y - scroll;
			hover = ease(hover, over() ? 1 : 0);
			if (hover > 0.01f) {
				Draw.round(x - 6, top, cw + 12, ROW, 3, Draw.alpha(Theme.HOVER, a * hover));
			}
			Draw.rect(x, top + ROW - 0.5f, cw, 0.5f, Draw.alpha(Theme.LINE, a));
			float room = cw - control(a, top + ROW / 2) - 12;
			Fonts.left(Fonts.fit(title, room, 8, Fonts.MEDIUM), x, top + 10.5f, 8, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
			Fonts.left(Fonts.fit(desc, room, 6.5f, Fonts.MEDIUM), x, top + 20.5f, 6.5f, Fonts.MEDIUM, Draw.alpha(Theme.DIM, a));
		}

		/** Draws the control on the right and returns its width. */
		abstract float control(float a, float cy);

		abstract void press(int button);

		void drag() {
		}

		void switchTo(boolean on, float a, float cy) {
			knob = knob < 0 ? (on ? 1 : 0) : ease(knob, on ? 1 : 0);
			float sx = x + cw - 18;
			Draw.round(sx, cy - 5, 18, 10, 5, Draw.alpha(Draw.mix(Theme.TRACK, Theme.TEXT, knob), a));
			Draw.circle(sx + 5 + knob * 8, cy, 3.4f, Draw.alpha(Draw.mix(Theme.DIM, Theme.INK, knob), a));
		}
	}

	private final class ModuleRow extends Row {
		final HudModule m;

		ModuleRow(HudModule m) {
			super(m.name, m.description);
			this.m = m;
		}

		float control(float a, float cy) {
			switchTo(m.enabled, a, cy);
			return 18;
		}

		void press(int button) {
			SoulHudApi.toggleModule(m.id);
		}
	}

	private final class OptRow extends Row {
		final Cfg.Opt o;

		OptRow(Cfg.Opt o) {
			super(o.name, o.desc);
			this.o = o;
		}

		float control(float a, float cy) {
			if (o.isSwitch()) {
				switchTo(o.on(), a, cy);
				return 18;
			}
			String value = o.choices != null ? o.choice() : number(o.get()) + (o.unit.equals("x") ? "" : " ") + o.unit;
			Fonts.right(value, x + cw, cy, 7.5f, Fonts.MEDIUM, Draw.alpha(Theme.TEXT, a));
			if (o.choices != null) {
				return Fonts.width(value, 7.5f, Fonts.MEDIUM);
			}
			float t = (float) ((o.get() - o.min) / (o.max - o.min));
			knob = knob < 0 ? t : ease(knob, t);
			float sx = sliderX();
			Draw.rect(sx, cy - 0.5f, SLIDER, 1, Draw.alpha(Theme.TRACK, a));
			Draw.rect(sx, cy - 0.5f, SLIDER * knob, 1, Draw.alpha(Theme.TEXT, a));
			Draw.circle(sx + SLIDER * knob, cy, 2.6f + hover * 0.6f, Draw.alpha(Theme.TEXT, a));
			return x + cw - sx;
		}

		private float sliderX() {
			return x + cw - SLIDER - 38;
		}

		void press(int button) {
			if (o.isSwitch() || o.choices != null) {
				o.cycle(button == 1 ? -1 : 1);
				Cfg.save();
			} else if (mx >= sliderX() - 6) {
				dragging = this;
				drag();
			}
		}

		@Override
		void drag() {
			o.set(o.min + (mx - sliderX()) / SLIDER * (o.max - o.min));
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

		float control(float a, float cy) {
			String v = value.get();
			float vw = Fonts.width(v, 7.5f, Fonts.MEDIUM);
			Fonts.right(v, x + cw, cy, 7.5f, Fonts.MEDIUM, Draw.alpha(Draw.mix(Theme.DIM, Theme.TEXT, hover), a));
			return vw;
		}

		void press(int button) {
			action.run();
		}
	}

	private static String number(double v) {
		return v == Math.rint(v) ? Integer.toString((int) v) : Double.toString(v);
	}

	private float bodyTop() {
		return py + 36;
	}

	@Override
	protected void layout() {
		pw = Math.min(w - 40, 400);
		ph = Math.min(h - 36, 270);
		px = (w - pw) / 2;
		py = (h - ph) / 2;
		rows.clear();
		if (tab == 0) {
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
				rows.add(new ActionRow("Video Settings", "All renderer options (Argentum)", () -> "Open", () -> minecraft.openScreen(new VideoOptionsScreen(this, minecraft.options))));
			}
			for (Cfg.Opt o : Cfg.ALL) {
				if (o.tab == TAB_OPTS[tab]) {
					rows.add(new OptRow(o));
				}
			}
			if (tab == 4) {
				rows.add(new ActionRow("Quick Play", "Jump into a game (key: G)", () -> "Open", () -> minecraft.openScreen(new QuickPlayScreen(this))));
			}
		}
		for (int i = 0; i < rows.size(); i++) {
			Row c = rows.get(i);
			c.x = px + SIDE + 14;
			c.cw = pw - SIDE - 30;
			c.y = bodyTop() + i * ROW;
		}
		scrollTo = Math.min(scrollTo, maxScroll());
	}

	private float maxScroll() {
		float content = rows.size() * ROW;
		return Math.max(0, content - (py + ph - 10 - bodyTop()));
	}

	@Override
	protected void paint(float a) {
		if (minecraft.world == null) {
			SoulTitleScreen.wallpaper(w, h, 0, 0);
		}
		Draw.rect(0, 0, w, h, Draw.alpha(0x80000000, a));
		scroll = ease(scroll, scrollTo);

		Draw.round(px, py, pw, ph, 4, Draw.alpha(Theme.PANEL, a));
		Draw.rect(px + SIDE, py, 0.5f, ph, Draw.alpha(Theme.LINE, a));
		Fonts.spaced("SOUL", px + 14 + Fonts.width("SOUL", 9, Fonts.SEMI, 2) / 2, py + 19, 9, Fonts.SEMI, Draw.alpha(Theme.TEXT, a), 2);
		for (int i = 0; i < TABS.length; i++) {
			boolean on = i == tab;
			Fonts.left(TABS[i], px + 14, tabY(i) + 9, 8, Fonts.MEDIUM, Draw.alpha(on || overTab(i) ? Theme.TEXT : Theme.DIM, a));
			if (on) {
				Draw.rect(px, tabY(i) + 3, 1.5f, 12, Draw.alpha(Theme.TEXT, a));
			}
		}
		Fonts.left("Edit HUD", px + 14, py + ph - 19, 8, Fonts.MEDIUM, Draw.alpha(overEdit() ? Theme.TEXT : Theme.DIM, a));
		Fonts.left(TABS[tab], px + SIDE + 14, py + 19, 10, Fonts.SEMI, Draw.alpha(Theme.TEXT, a));

		if (dragging != null) {
			dragging.drag();
		}
		Draw.clip(px + SIDE + 1, bodyTop() - 1, pw - SIDE - 2, py + ph - 10 - bodyTop() + 2);
		for (Row c : rows) {
			if (c.y - scroll < py + ph && c.y - scroll + ROW > bodyTop() - 2) {
				c.render(a);
			}
		}
		Draw.unclip();
		float max = maxScroll();
		if (max > 0) {
			float view = py + ph - 10 - bodyTop();
			float bar = view * view / (view + max);
			Draw.rect(px + pw - 4, bodyTop() + (view - bar) * scroll / max, 1, bar, Draw.alpha(0x40FFFFFF, a));
		}
	}

	private float tabY(int i) {
		return py + 38 + i * 19;
	}

	private boolean overTab(int i) {
		return mx >= px && mx < px + SIDE && my >= tabY(i) && my < tabY(i) + 18;
	}

	private boolean overEdit() {
		return mx >= px && mx < px + SIDE && my >= py + ph - 28 && my < py + ph - 10;
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		super.mouseClicked(mouseX, mouseY, button);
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
		if (overEdit()) {
			click();
			minecraft.openScreen(new HudEditScreen(this));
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

	public void show(int i) {
		tab = i;
		scroll = 0;
		scrollTo = 0;
		init();
	}

	@Override
	protected void mouseReleased(int mouseX, int mouseY, int button) {
		super.mouseReleased(mouseX, mouseY, button);
		if (dragging != null) {
			dragging = null;
			Cfg.save();
		}
	}

	@Override
	public void handleMouse() {
		super.handleMouse();
		int wheel = Mouse.getEventDWheel();
		if (wheel != 0) {
			scrollTo = Math.max(0, Math.min(maxScroll(), scrollTo - Math.signum(wheel) * ROW));
		}
	}

	@Override
	protected void keyPressed(char chr, int key) {
		if (key == 1 || key == dev.soulclient.pvp.SoulPvp.MENU_KEY.getKeyCode()) {
			minecraft.openScreen(parent);
			if (minecraft.screen == null) {
				minecraft.lockMouse();
			}
		}
	}

	@Override
	public void removed() {
		Cfg.save();
	}

	@Override
	public boolean shouldPauseGame() {
		return false;
	}
}
