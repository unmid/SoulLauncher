package dev.soulclient.pvp.soul;

import com.google.gson.Gson;
import dev.soulclient.pvp.SoulPvp;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One cosmetic from catalog.json, the file the launcher's Locker page reads too. */
public final class Item {
	public static final String[] SLOTS = {"cape", "hat", "face", "back", "aura", "badge"};
	public static final String[] SLOT_NAMES = {"Capes", "Hats", "Faces", "Backs", "Auras", "Badges"};

	public String id;
	public String slot;
	public String name;
	public String rarity;
	/** In coins; 0 is free. */
	public int price;
	/** Only won on the daily wheel. */
	public boolean wheel;
	// cape
	String tex;
	public int frames;
	int ms;
	// hat, face, back
	Model model;
	Aura aura;
	public int badge;
	/** Official capes only, the ones an account has from Minecraft: picture on this PC, and whether it is on. */
	String file;
	public boolean active;
	/** Place in pictures.png, in catalog order. */
	public transient int picture;

	/** Colored boxes in skin pixels: x right, y up, z towards the face. */
	static final class Model {
		String at;
		String[] colors;
		Part[] parts;
		/** Wings: beat harder while running or in the air. */
		boolean flap;
	}

	static final class Part {
		/** Hang on this one and move with it, like the tip of a wing. */
		Part[] parts;
		float[] pivot;
		float[] rot;
		float[][] boxes;
		boolean glow;
		float alpha = 1;
		float[] swing;
		float[] spin;
		float[] move;
		float period;
		float phase;
		/** Compiled display list, 0 until first drawn. */
		transient int list;
	}

	static final class Aura {
		int sprite;
		String[] colors;
		String move;
		int n;
		float r;
		float h;
		float speed;
		float size;
		float turn;
	}

	/** From Minecraft itself, so everybody sees it, with or without Soul Client. */
	public boolean official() {
		return file != null;
	}

	private static final class Catalog {
		List<Item> items;
	}

	private static Map<String, Item> all;

	public static Map<String, Item> all() {
		if (all == null) {
			Map<String, Item> map = new LinkedHashMap<>();
			try (Reader r = new InputStreamReader(Item.class.getResourceAsStream("/assets/soulclient/cosmetics/catalog.json"), StandardCharsets.UTF_8)) {
				for (Item i : new Gson().fromJson(r, Catalog.class).items) {
					i.picture = map.size();
					map.put(i.id, i);
				}
			} catch (Exception e) {
				SoulPvp.LOG.warn("No cosmetics", e);
			}
			all = Collections.unmodifiableMap(map);
		}
		return all;
	}

	public static List<Item> in(String slot) {
		List<Item> out = new ArrayList<>();
		for (Item i : all().values()) {
			if (i.slot.equals(slot)) {
				out.add(i);
			}
		}
		return out;
	}
}
