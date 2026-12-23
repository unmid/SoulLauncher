package dev.soulclient.hud.core;

/**
 * Drag-to-move layout editor. Input is polled (button state + cursor passed
 * in every frame) so the per-version Screen classes stay tiny and never touch
 * Minecraft's input-event signatures, which change between versions.
 *
 * <ul>
 *   <li>Left-drag a module to move it; it snaps to edges and centre lines.</li>
 *   <li>Right-click a module to hide it (bring it back from the Soul menu).</li>
 * </ul>
 */
public final class HudEditor {
    private static final int SNAP = 5;
    private static final int GUIDE = 0x995EEAD4;

    private HudModule dragging;
    private int grabDx;
    private int grabDy;
    private boolean wasLeft;
    private boolean wasRight;
    private int guideX = -1;
    private int guideY = -1;

    /** Draw the editor frame. Returns true while a module is being dragged. */
    public boolean render(HudGfx g, HudData live, int sw, int sh, int mouseX, int mouseY,
                          boolean leftDown, boolean rightDown) {
        HudData d = new PreviewData(live);
        Modules.CpsCounter.update(live);

        // dim the world and draw a faint centre cross
        g.fill(0, 0, sw, sh, 0x55000000);
        g.fill(sw / 2, 0, sw / 2 + 1, sh, 0x18FFFFFF);
        g.fill(0, sh / 2, sw, sh / 2 + 1, 0x18FFFFFF);

        HudModule hovered = null;
        for (HudModule m : SoulHudApi.modules()) {
            if (!m.enabled) {
                continue;
            }
            if (m == dragging) {
                move(g, d, m, sw, sh, mouseX, mouseY);
            }
            if (!SoulHudApi.drawModule(g, d, m, sw, sh)) {
                continue;
            }
            if (contains(m, mouseX, mouseY)) {
                hovered = m;
            }
        }
        // outlines on top so they read over every module
        for (HudModule m : SoulHudApi.modules()) {
            if (!m.enabled || m.drawnW <= 0) {
                continue;
            }
            int c = m == dragging ? HudStyle.accent() : m == hovered ? 0xCCFFFFFF : 0x40FFFFFF;
            outline(g, m.drawnX - 1, m.drawnY - 1, m.drawnW + 2, m.drawnH + 2, c);
        }
        if (dragging != null) {
            if (guideX >= 0) {
                g.fill(guideX, 0, guideX + 1, sh, GUIDE);
            }
            if (guideY >= 0) {
                g.fill(0, guideY, sw, guideY + 1, GUIDE);
            }
        }

        // input edges
        if (leftDown && !wasLeft && hovered != null) {
            dragging = hovered;
            grabDx = mouseX - hovered.drawnX;
            grabDy = mouseY - hovered.drawnY;
        }
        if (!leftDown && wasLeft && dragging != null) {
            dragging = null;
            guideX = -1;
            guideY = -1;
            SoulHudApi.save();
        }
        if (rightDown && !wasRight && hovered != null && dragging == null) {
            hovered.enabled = false;
            SoulHudApi.save();
        }
        wasLeft = leftDown;
        wasRight = rightDown;

        // hint pill
        String hint = hovered != null && dragging == null
                ? hovered.name + "  ·  drag to move  ·  right-click to hide"
                : "Drag modules to move them  ·  Esc to save";
        int hw = g.width(hint) + 16;
        int hx = (sw - hw) / 2;
        int hy = sh - 46;
        g.fill(hx, hy, hx + hw, hy + 16, 0xCC0B0F16);
        g.fill(hx, hy, hx + 2, hy + 16, HudStyle.accent());
        g.text(hint, hx + 9, hy + 4, 0xFFFFFFFF, false);
        return dragging != null;
    }

    private void move(HudGfx g, HudData d, HudModule m, int sw, int sh, int mouseX, int mouseY) {
        int w = Math.max(1, m.width(g, d));
        int h = Math.max(1, m.height(g, d));
        int x = mouseX - grabDx;
        int y = mouseY - grabDy;
        guideX = -1;
        guideY = -1;
        // snap: edges, then centre lines
        if (Math.abs(x) < SNAP) {
            x = 0;
        } else if (Math.abs(x + w - sw) < SNAP) {
            x = sw - w;
        } else if (Math.abs(x + w / 2 - sw / 2) < SNAP) {
            x = sw / 2 - w / 2;
            guideX = sw / 2;
        }
        if (Math.abs(y) < SNAP) {
            y = 0;
        } else if (Math.abs(y + h - sh) < SNAP) {
            y = sh - h;
        } else if (Math.abs(y + h / 2 - sh / 2) < SNAP) {
            y = sh / 2 - h / 2;
            guideY = sh / 2;
        }
        int freeW = Math.max(1, sw - w);
        int freeH = Math.max(1, sh - h);
        m.fx = SoulHudApi.clamp01(x / (float) freeW);
        m.fy = SoulHudApi.clamp01(y / (float) freeH);
    }

    public boolean dragging() {
        return dragging != null;
    }

    public void close() {
        dragging = null;
        SoulHudApi.save();
    }

    private static boolean contains(HudModule m, int x, int y) {
        return m.drawnW > 0 && x >= m.drawnX && x < m.drawnX + m.drawnW && y >= m.drawnY && y < m.drawnY + m.drawnH;
    }

    private static void outline(HudGfx g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y + 1, x + 1, y + h - 1, c);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    /** Believable sample values so the layout can be arranged from the menus. */
    private static final class PreviewData implements HudData {
        private final HudData live;

        PreviewData(HudData live) {
            this.live = live;
        }

        public boolean inWorld() { return true; }
        public int fps() { return live.fps(); }
        public double x() { return live.inWorld() ? live.x() : 128.4; }
        public double y() { return live.inWorld() ? live.y() : 64.0; }
        public double z() { return live.inWorld() ? live.z() : -256.7; }
        public float yaw() { return live.inWorld() ? live.yaw() : 180f; }
        public int ping() { return live.ping() >= 0 ? live.ping() : 42; }
        public boolean forward() { return live.forward(); }
        public boolean back() { return live.back(); }
        public boolean left() { return live.left(); }
        public boolean right() { return live.right(); }
        public boolean jump() { return live.jump(); }
        public boolean attack() { return live.attack(); }
        public boolean use() { return live.use(); }
        public String armorText(int slot) {
            String t = live.inWorld() ? live.armorText(slot) : null;
            return t != null ? t : String.valueOf(363 - slot * 40);
        }
        public String server() {
            String s = live.server();
            return s != null ? s : "play.example.net";
        }
    }
}
