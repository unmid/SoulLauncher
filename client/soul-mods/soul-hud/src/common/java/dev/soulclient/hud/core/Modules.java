package dev.soulclient.hud.core;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.List;

/** Every built-in HUD module. Minimal on purpose: flat boxes, two colours. */
public final class Modules {
    private Modules() {
    }

    /** Fresh instances in menu order. */
    public static List<HudModule> all() {
        // Arrays.asList, not List.of: this core also compiles for Java 8 (Minecraft 1.8.9).
        return java.util.Arrays.asList(
                new Watermark(), new Fps(), new Cps(), new Ping(), new Coords(),
                new Keystrokes(), new Armor(), new Clock(), new Server());
    }

    // ---------------------------------------------------------------------

    static final class Watermark extends HudModule {
        Watermark() {
            super("watermark", "Watermark", "Soul Client tag in the corner", true, 4, 4);
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return g.width("SOUL") + PAD * 2 + 4;
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            int w = width(g, d);
            box(g, x, y, w, LINE_BOX_H);
            g.fill(x, y, x + 2, y + LINE_BOX_H, HudStyle.accent());
            g.text("SOUL", x + PAD + 3, y + 4, HudStyle.TEXT, HudStyle.shadow);
        }
    }

    static final class Fps extends HudModule {
        Fps() {
            super("fps", "FPS", "Frames per second", true, 4, 22);
        }

        private static String value(HudData d) {
            return Integer.toString(d.fps());
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return lineWidth(g, "FPS", value(d));
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            line(g, "FPS", value(d), x, y);
        }
    }

    /** Clicks per second, counted from press edges seen every frame. */
    public static final class CpsCounter {
        private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
        private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();
        private static boolean wasLeft;
        private static boolean wasRight;

        private CpsCounter() {
        }

        public static void update(HudData d) {
            long now = System.currentTimeMillis();
            boolean l = d.inWorld() && d.attack();
            boolean r = d.inWorld() && d.use();
            if (l && !wasLeft) {
                LEFT.addLast(now);
            }
            if (r && !wasRight) {
                RIGHT.addLast(now);
            }
            wasLeft = l;
            wasRight = r;
            while (!LEFT.isEmpty() && now - LEFT.peekFirst() > 1000) {
                LEFT.removeFirst();
            }
            while (!RIGHT.isEmpty() && now - RIGHT.peekFirst() > 1000) {
                RIGHT.removeFirst();
            }
        }

        public static int left() {
            return LEFT.size();
        }

        public static int right() {
            return RIGHT.size();
        }
    }

    static final class Cps extends HudModule {
        Cps() {
            super("cps", "CPS", "Left | right clicks per second", true, 4, 40);
        }

        private static String value() {
            return CpsCounter.left() + " | " + CpsCounter.right();
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return lineWidth(g, "CPS", value());
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            line(g, "CPS", value(), x, y);
        }
    }

    static final class Ping extends HudModule {
        Ping() {
            super("ping", "Ping", "Server latency (multiplayer only)", true, 4, 58);
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return d.ping() < 0 ? 0 : lineWidth(g, "PING", d.ping() + " ms");
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            line(g, "PING", d.ping() + " ms", x, y);
        }
    }

    static final class Coords extends HudModule {
        private static final String[] FACING = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        private static final String[] AXIS = {"+Z", "", "-X", "", "-Z", "", "+X", ""};

        Coords() {
            super("coords", "Coordinates", "Position and facing direction", true, 4, 76);
        }

        private static String[][] rows(HudData d) {
            int dir = Math.floorMod(Math.round(d.yaw() / 45f), 8);
            String facing = FACING[dir] + (AXIS[dir].isEmpty() ? "" : " (" + AXIS[dir] + ")");
            return new String[][]{
                    {"X", fmt(d.x())},
                    {"Y", fmt(d.y())},
                    {"Z", fmt(d.z())},
                    {"F", facing},
            };
        }

        private static String fmt(double v) {
            return Long.toString((long) Math.floor(v));
        }

        @Override
        public int width(HudGfx g, HudData d) {
            int w = 0;
            for (String[] r : rows(d)) {
                w = Math.max(w, labelledWidth(g, r[0], r[1]));
            }
            return w + PAD * 2;
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return 4 * LINE_H + PAD * 2 - 1;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            box(g, x, y, width(g, d), height(g, d));
            String[][] rows = rows(d);
            for (int i = 0; i < rows.length; i++) {
                labelled(g, rows[i][0], rows[i][1], x + PAD, y + PAD + i * LINE_H);
            }
        }
    }

    static final class Keystrokes extends HudModule {
        private static final int K = 22;
        private static final int GAP = 2;

        Keystrokes() {
            super("keystrokes", "Keystrokes", "WASD, mouse buttons and space", true, -4, -4);
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return K * 3 + GAP * 2;
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return K * 2 + GAP * 3 + 16 + 9;
        }

        private static void key(HudGfx g, int x, int y, int w, int h, String label, boolean down) {
            g.fill(x, y, x + w, y + h, down ? HudStyle.KEY_DOWN : HudStyle.KEY_BG);
            int tx = x + (w - g.width(label)) / 2;
            int ty = y + (h - 8) / 2;
            g.text(label, tx, ty, down ? HudStyle.KEY_DOWN_TEXT : HudStyle.TEXT, !down && HudStyle.shadow);
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            int row2 = y + K + GAP;
            key(g, x + K + GAP, y, K, K, "W", d.forward());
            key(g, x, row2, K, K, "A", d.left());
            key(g, x + K + GAP, row2, K, K, "S", d.back());
            key(g, x + (K + GAP) * 2, row2, K, K, "D", d.right());
            int row3 = row2 + K + GAP;
            int half = (K * 3 + GAP * 2 - GAP) / 2;
            int l = CpsCounter.left();
            int r = CpsCounter.right();
            key(g, x, row3, half, 16, l > 0 ? l + " CPS" : "LMB", d.attack());
            key(g, x + half + GAP, row3, half, 16, r > 0 ? r + " CPS" : "RMB", d.use());
            int row4 = row3 + 16 + GAP;
            int full = K * 3 + GAP * 2;
            g.fill(x, row4, x + full, row4 + 9, d.jump() ? HudStyle.KEY_DOWN : HudStyle.KEY_BG);
            g.fill(x + full / 2 - 9, row4 + 4, x + full / 2 + 9, row4 + 5,
                    d.jump() ? HudStyle.KEY_DOWN_TEXT : HudStyle.TEXT);
        }
    }

    static final class Armor extends HudModule {
        Armor() {
            super("armor", "Armor", "Worn armor and durability", true, -4, 60);
        }

        private static int count(HudData d) {
            int n = 0;
            for (int i = 0; i < 4; i++) {
                if (d.armorText(i) != null) {
                    n++;
                }
            }
            return n;
        }

        @Override
        public int width(HudGfx g, HudData d) {
            int w = 0;
            for (int i = 0; i < 4; i++) {
                String t = d.armorText(i);
                if (t != null) {
                    w = Math.max(w, g.width(t));
                }
            }
            return count(d) == 0 ? 0 : 16 + 4 + w + PAD * 2;
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return count(d) * 17 + PAD * 2 - 1;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            box(g, x, y, width(g, d), height(g, d));
            int row = 0;
            for (int i = 0; i < 4; i++) {
                String t = d.armorText(i);
                if (t == null) {
                    continue;
                }
                int ry = y + PAD + row * 17;
                g.armorItem(i, x + PAD, ry);
                g.text(t, x + PAD + 20, ry + 4, HudStyle.TEXT, HudStyle.shadow);
                row++;
            }
        }
    }

    static final class Clock extends HudModule {
        private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm");

        Clock() {
            super("clock", "Clock", "Real-world time", false, -4, 140);
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return lineWidth(g, "TIME", LocalTime.now().format(FMT));
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            line(g, "TIME", LocalTime.now().format(FMT), x, y);
        }
    }

    static final class Server extends HudModule {
        Server() {
            super("server", "Server", "Address of the server you're on", false, 4, 124);
        }

        @Override
        public int width(HudGfx g, HudData d) {
            return d.server() == null ? 0 : lineWidth(g, "IP", d.server());
        }

        @Override
        public int height(HudGfx g, HudData d) {
            return LINE_BOX_H;
        }

        @Override
        public void draw(HudGfx g, HudData d, int x, int y) {
            line(g, "IP", d.server(), x, y);
        }
    }
}
