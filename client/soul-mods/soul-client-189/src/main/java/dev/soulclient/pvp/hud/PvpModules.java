package dev.soulclient.pvp.hud;

import dev.soulclient.hud.core.HudData;
import dev.soulclient.hud.core.HudGfx;
import dev.soulclient.hud.core.HudModule;
import dev.soulclient.hud.core.HudStyle;
import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.Combat;
import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.Movement;
import dev.soulclient.pvp.hypixel.Game;
import dev.soulclient.pvp.soul.Link;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;

/** HUD modules only the PvP client has. */
public final class PvpModules {
	private PvpModules() {
	}

	/** Adds them to the shared ones, with our own places for everything. */
	public static void register() {
		SoulHudApi.register(all());
		// Counters stack in the top left. Armor sits by the hotbar, because servers
		// fill the right side with a scoreboard.
		for (HudModule m : SoulHudApi.modules()) {
			switch (m.id) {
				case "watermark": m.defaults(false, 4, 236); break;
				case "fps": m.defaults(true, 4, 4); break;
				case "cps": m.defaults(true, 4, 22); break;
				case "ping": m.defaults(true, 4, 40); break;
				case "coords": m.defaults(true, 4, 58); break;
				case "server": m.defaults(false, 4, 218); break;
				case "armor": m.defaults(true, -80, -4); break;
				default:
			}
		}
		HudStyle.accentIndex = 6; // grey labels, white values; the saved choice wins
	}

	private static HudModule[] all() {
		return new HudModule[]{
				new Line("sprint", "Sprint Status", "Sprint or sneak toggled", true, 4, -4, null) {
					String value() {
						return Movement.status();
					}
				},
				new Line("combo", "Combo", "Hits in a row without being hit", true, 4, 110, "COMBO") {
					String value() {
						return Combat.combo() < 2 ? null : Integer.toString(Combat.combo());
					}
				},
				new Line("reach", "Reach Display", "Distance of your last hit", false, 4, 146, "REACH") {
					String value() {
						return Combat.lastReach() <= 0 ? null : String.format(java.util.Locale.ROOT, "%.2f", Combat.lastReach());
					}
				},
				new Line("speed", "Speed", "Blocks per second", false, 4, 164, "BPS") {
					String value() {
						return String.format(java.util.Locale.ROOT, "%.1f", Movement.speed());
					}
				},
				new Line("memory", "Memory", "How much RAM the game uses", false, 4, 182, "RAM") {
					String value() {
						Runtime r = Runtime.getRuntime();
						return (r.totalMemory() - r.freeMemory()) * 100 / r.maxMemory() + "%";
					}
				},
				new Line("game", "Game Info", "Mode and map, from the scoreboard", false, 4, 200, null) {
					String value() {
						return Game.name().isEmpty() ? null : Game.map().isEmpty() ? Game.name() : Game.name() + " \u00b7 " + Game.map();
					}
				},
				new Line("session", "Session Stats", "Wins, losses and kills since you started", true, 4, 128, "SESSION") {
					String value() {
						return Game.session();
					}
				},
				new Line("clock", "Clock", "Time of day", false, 4, 254, null) {
					String value() {
						return new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date());
					}
				},
				new Line("playtime", "Play Time", "How long you played today", false, 4, 272, "TODAY") {
					String value() {
						return Link.state().on ? Link.span(Link.state().today) : null;
					}
				},
				new Potions(), new Held(), new Resources(),
		};
	}

	/** One line of text; null hides it, except in the layout editor. */
	private abstract static class Line extends HudModule {
		private final String label;

		Line(String id, String name, String desc, boolean on, int x, int y, String label) {
			super(id, name, desc, on, x, y);
			this.label = label;
		}

		abstract String value();

		private String shown() {
			String v = !Mc.inGame() ? null : value();
			return v == null && SoulHudApi.editing ? (label == null ? name : "0") : v;
		}

		@Override
		public int width(HudGfx g, HudData d) {
			String v = shown();
			return v == null ? 0 : lineWidth(g, label, v);
		}

		@Override
		public int height(HudGfx g, HudData d) {
			return LINE_BOX_H;
		}

		@Override
		public void draw(HudGfx g, HudData d, int x, int y) {
			line(g, label, shown(), x, y);
		}
	}

	private static final class Potions extends HudModule {
		Potions() {
			super("potions", "Potion Effects", "Active effects and time left", true, -4, 4);
		}

		private static List<String[]> rows() {
			List<String[]> out = Mc.inGame() ? Mc.effects() : new ArrayList<>();
			if (out.isEmpty() && SoulHudApi.editing) {
				out.add(new String[]{"Speed II", "1:30", String.valueOf(0xFF7CAFC6)});
			}
			return out;
		}

		@Override
		public int width(HudGfx g, HudData d) {
			int w = 0;
			for (String[] r : rows()) {
				w = Math.max(w, g.width(r[0]) + 8 + g.width(r[1]));
			}
			return w == 0 ? 0 : w + PAD * 2 + 5;
		}

		@Override
		public int height(HudGfx g, HudData d) {
			return rows().size() * (LINE_H + 1) + PAD * 2 - 2;
		}

		@Override
		public void draw(HudGfx g, HudData d, int x, int y) {
			int w = width(g, d);
			box(g, x, y, w, height(g, d));
			int ry = y + PAD;
			for (String[] r : rows()) {
				g.fill(x + PAD, ry, x + PAD + 2, ry + 8, Integer.parseInt(r[2]));
				g.text(r[0], x + PAD + 5, ry, HudStyle.TEXT, HudStyle.shadow);
				g.text(r[1], x + w - PAD - g.width(r[1]), ry, HudStyle.accent(), HudStyle.shadow);
				ry += LINE_H + 1;
			}
		}
	}

	/** Icons with counts in a row. */
	private abstract static class ItemRow extends HudModule {
		ItemRow(String id, String name, String desc, boolean on, int x, int y) {
			super(id, name, desc, on, x, y);
		}

		abstract List<ItemStack> items();

		abstract String count(ItemStack s);

		@Override
		public int width(HudGfx g, HudData d) {
			int w = 0;
			for (ItemStack s : items()) {
				w += 18 + g.width(count(s)) + 6;
			}
			return w == 0 ? 0 : w - 6 + PAD * 2;
		}

		@Override
		public int height(HudGfx g, HudData d) {
			return 16 + PAD;
		}

		@Override
		public void draw(HudGfx g, HudData d, int x, int y) {
			box(g, x, y, width(g, d), height(g, d));
			int ix = x + PAD;
			for (ItemStack s : items()) {
				String c = count(s);
				Mc.item(s, ix, y + PAD / 2);
				g.text(c, ix + 18, y + 6, HudStyle.TEXT, HudStyle.shadow);
				ix += 18 + g.width(c) + 6;
			}
		}
	}

	private static final class Held extends ItemRow {
		Held() {
			super("held", "Held Item", "Durability, blocks or arrows left", true, -80, -76);
		}

		@Override
		List<ItemStack> items() {
			List<ItemStack> out = new ArrayList<>(1);
			ItemStack s = Mc.inGame() ? Mc.held() : null;
			if (s != null && count(s) != null) {
				out.add(s.getItem() == Items.BOW ? new ItemStack(Items.ARROW) : s);
			} else if (s == null && SoulHudApi.editing) {
				out.add(new ItemStack(Items.ARROW));
			}
			return out;
		}

		@Override
		String count(ItemStack s) {
			if (s.getItem() == Items.BOW || s.getItem() == Items.ARROW) {
				return Integer.toString(!Mc.inGame() ? 0 : Mc.count(Items.ARROW));
			}
			if (s.isDamageable()) {
				return Integer.toString(s.getMaxDamage() - s.getDamage());
			}
			int same = Mc.countSame(s);
			return same < 0 ? null : Integer.toString(same);
		}
	}

	/** Bed Wars currency in your inventory. */
	private static final class Resources extends ItemRow {
		private static final Item[] KINDS = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.EMERALD};

		Resources() {
			super("resources", "Bed Wars Resources", "Ingots and gems you carry", false, -4, -84);
		}

		@Override
		List<ItemStack> items() {
			List<ItemStack> out = new ArrayList<>();
			for (Item i : KINDS) {
				if (SoulHudApi.editing || Mc.inGame() && Mc.count(i) > 0) {
					out.add(new ItemStack(i));
				}
			}
			return out;
		}

		@Override
		String count(ItemStack s) {
			return Integer.toString(!Mc.inGame() ? 0 : Mc.count(s.getItem()));
		}
	}
}
