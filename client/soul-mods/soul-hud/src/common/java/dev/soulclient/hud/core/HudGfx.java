package dev.soulclient.hud.core;

/** The few drawing calls the HUD needs; one small adapter per Minecraft mapping. */
public interface HudGfx {
    void fill(int x1, int y1, int x2, int y2, int argb);

    /** Module background; adapters may round the corners. */
    default void box(int x1, int y1, int x2, int y2, int argb) {
        fill(x1, y1, x2, y2, argb);
    }

    void text(String s, int x, int y, int argb, boolean shadow);

    int width(String s);

    /** Draws worn armor piece {@code slot} (0 helmet … 3 boots) as a 16x16 icon; false when empty. */
    boolean armorItem(int slot, int x, int y);
}
