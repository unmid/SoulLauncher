package dev.soulclient.pvp.ui;

/** Warm dark greys with the gold of the Soul mark for everything that is on or chosen. */
final class Theme {
	private Theme() {
	}

	static final int TEXT = 0xFFFFFFFF;
	static final int GOLD = 0xFFEDB94A;
	static final int DIM = 0xFF9A9A9A;
	static final int FAINT = 0xFF6B6B6B;
	static final int INK = 0xFF0C0C0C;
	/** Buttons over the game or wallpaper. */
	static final int GLASS = 0xA6121113;
	static final int PANEL = 0xF7131214;
	static final int LINE = 0x14FFFFFF;
	static final int HOVER = 0x0DFFFFFF;
	static final int TRACK = 0xFF333333;
	static final int TILE = 0xFF1D1C1F;
	static final int TILE_HOVER = 0xFF29272B;

	static int rarity(String r) {
		switch (r) {
			case "uncommon": return 0xFF7CC49A;
			case "rare": return 0xFF6EA8D8;
			case "epic": return 0xFFE08A52;
			case "legendary": return GOLD;
			case "official": return 0xFFDAD7D0;
			case "mythic": return 0xFF5FC8FF;
			default: return 0xFF8A8A8E;
		}
	}
}
