package dev.soulclient.pvp.soul;

import dev.soulclient.pvp.Cfg;

import java.util.Map;
import java.util.UUID;

/** What one player wears. */
public final class Look {
	public static final Look NONE = new Look();
	/** Shown on our own player in the Locker while the mouse is over an item. */
	public static Look preview;
	/** Direction the preview faces, in degrees. */
	public static float turn;

	public Item cape;
	public Item hat;
	public Item face;
	public Item back;
	public Item aura;
	public Item badge;

	public boolean wings() {
		return back != null && back.model.flap;
	}

	static Look of(Map<String, String> ids) {
		Look l = new Look();
		for (String id : ids.values()) {
			l.put(Item.all().get(id));
		}
		return l;
	}

	public Look with(Item i) {
		Look l = new Look();
		for (String slot : Item.SLOTS) {
			l.put(get(slot));
		}
		l.put(i);
		if (i.slot.equals("cape") && l.wings()) {
			l.back = null; // never both
		}
		return l;
	}

	private void put(Item i) {
		if (i == null) {
			return;
		}
		switch (i.slot) {
			case "cape": cape = i; break;
			case "hat": hat = i; break;
			case "face": face = i; break;
			case "back": back = i; break;
			case "aura": aura = i; break;
			case "badge": badge = i; break;
			default:
		}
	}

	public Item get(String slot) {
		switch (slot) {
			case "cape": return cape;
			case "hat": return hat;
			case "face": return face;
			case "back": return back;
			case "aura": return aura;
			default: return badge;
		}
	}

	/** The look to draw now: nothing for invisible or far players, so cosmetics never give anybody away. */
	public static Look on(boolean invisible, boolean self, UUID id, double distanceSq) {
		if (invisible) {
			return NONE;
		}
		if (self) {
			return preview != null ? preview : Cfg.COSMETICS.on() ? Link.state().look : NONE;
		}
		if (!Cfg.COSMETICS.on() || !Cfg.OTHERS_COSMETICS.on()) {
			return NONE;
		}
		Look l = Link.state().looks.get(id);
		double max = Cfg.COSMETIC_DISTANCE.get();
		return l == null || distanceSq > max * max ? NONE : l;
	}
}
