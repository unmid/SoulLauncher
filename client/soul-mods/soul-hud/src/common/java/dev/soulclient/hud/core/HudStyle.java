package dev.soulclient.hud.core;

/** Global HUD look, user-tweakable from the Soul menu and saved with the layout. */
public final class HudStyle {
    private HudStyle() {
    }

    public static final int TEXT = 0xFFFFFFFF;
    public static final int TEXT_DIM = 0xFFB4BCC8;
    public static final int BG = 0x66000000;
    public static final int KEY_BG = 0x66000000;
    public static final int KEY_DOWN = 0xD9FFFFFF;
    public static final int KEY_DOWN_TEXT = 0xFF0B0F16;

    /** Soul teal by default; any ARGB the user picks otherwise. */
    public static final int[] ACCENTS = {0xFF5EEAD4, 0xFF38BDF8, 0xFFA78BFA, 0xFFFB7185, 0xFFFBBF24, 0xFFFFFFFF, 0xFFA8A8A8};
    public static final String[] ACCENT_NAMES = {"Soul", "Sky", "Violet", "Rose", "Amber", "White", "Grey"};

    public static boolean background = true;
    public static boolean shadow = true;
    public static int accentIndex = 0;

    public static int accent() {
        return ACCENTS[Math.floorMod(accentIndex, ACCENTS.length)];
    }
}
