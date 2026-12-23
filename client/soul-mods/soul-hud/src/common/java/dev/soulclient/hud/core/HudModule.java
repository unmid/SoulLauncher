package dev.soulclient.hud.core;

/**
 * One draggable HUD element.
 *
 * <p>Until the player moves it, a module sits at its default pixel spot
 * (negative = measured from the right / bottom edge). Once dragged, the
 * position is stored as a fraction (0..1) of the free space on each axis, so
 * it stays on screen and keeps hugging the same edge at any window size or
 * GUI scale.</p>
 */
public abstract class HudModule {
    public final String id;
    public final String name;
    public final String description;
    public boolean defaultEnabled;
    private int defaultPxX;
    private int defaultPxY;

    public boolean enabled;
    /** NaN = "use the default spot". */
    public float fx = Float.NaN;
    public float fy = Float.NaN;

    // last drawn bounds, for the layout editor's hit-testing
    int drawnX;
    int drawnY;
    int drawnW;
    int drawnH;

    protected HudModule(String id, String name, String description, boolean enabled, int pxX, int pxY) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.defaultEnabled = enabled;
        this.defaultPxX = pxX;
        this.defaultPxY = pxY;
        reset();
    }

    /** Change the defaults; for clients whose screen is laid out differently. */
    public final void defaults(boolean enabled, int pxX, int pxY) {
        defaultEnabled = enabled;
        defaultPxX = pxX;
        defaultPxY = pxY;
        reset();
    }

    public final void reset() {
        enabled = defaultEnabled;
        fx = Float.NaN;
        fy = Float.NaN;
    }

    /** Top-left pixel position for a module of size w x h on a sw x sh screen. */
    final int resolveX(int sw, int w) {
        int free = Math.max(0, sw - w);
        if (Float.isNaN(fx)) {
            int px = defaultPxX >= 0 ? defaultPxX : free + defaultPxX + 1;
            return clamp(px, 0, free);
        }
        return clamp(Math.round(fx * free), 0, free);
    }

    final int resolveY(int sh, int h) {
        int free = Math.max(0, sh - h);
        if (Float.isNaN(fy)) {
            int py = defaultPxY >= 0 ? defaultPxY : free + defaultPxY + 1;
            return clamp(py, 0, free);
        }
        return clamp(Math.round(fy * free), 0, free);
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Width in GUI pixels; 0 means "nothing to show right now" (skipped). */
    public abstract int width(HudGfx g, HudData d);

    public abstract int height(HudGfx g, HudData d);

    public abstract void draw(HudGfx g, HudData d, int x, int y);

    // ---- shared minimal look ---------------------------------------------

    public static final int PAD = 4;
    public static final int LINE_H = 10;

    /** Flat translucent box: the whole visual language of the HUD. */
    protected static void box(HudGfx g, int x, int y, int w, int h) {
        if (HudStyle.background) {
            g.box(x, y, x + w, y + h, HudStyle.BG);
        }
    }

    /** "label value" on one line: accent label, white value. */
    protected static void labelled(HudGfx g, String label, String value, int x, int y) {
        int lx = x;
        if (label != null && !label.isEmpty()) {
            g.text(label, x, y, HudStyle.accent(), HudStyle.shadow);
            lx += g.width(label) + 4;
        }
        g.text(value, lx, y, HudStyle.TEXT, HudStyle.shadow);
    }

    protected static int labelledWidth(HudGfx g, String label, String value) {
        return (label == null || label.isEmpty() ? 0 : g.width(label) + 4) + g.width(value);
    }

    /** Single-line boxed readout used by most modules. */
    protected static int lineWidth(HudGfx g, String label, String value) {
        return labelledWidth(g, label, value) + PAD * 2;
    }

    protected static void line(HudGfx g, String label, String value, int x, int y) {
        int w = lineWidth(g, label, value);
        box(g, x, y, w, LINE_H + PAD + 1);
        labelled(g, label, value, x + PAD, y + PAD - 1 + 1);
    }

    protected static final int LINE_BOX_H = LINE_H + PAD + 1;
}
