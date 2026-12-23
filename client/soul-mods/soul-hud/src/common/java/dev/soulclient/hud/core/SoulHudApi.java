package dev.soulclient.hud.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The HUD's brain, shared by every Minecraft version: module list, layout
 * persistence, the drag editor, and the static API the Soul menu (soul-ui)
 * reaches through reflection.
 */
public final class SoulHudApi {
    private SoulHudApi() {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<HudModule> MODULES = new ArrayList<>(Modules.all());

    /** Adds version-specific modules. Call before the first frame, so their saved layout loads too. */
    public static void register(HudModule... extra) {
        MODULES.addAll(Arrays.asList(extra));
    }

    /** Master switch (F6). */
    public static boolean visible = true;
    /** True while the layout editor screen is open. */
    public static boolean editing;

    /** Set by the version adapter: opens the layout editor screen. */
    public static Runnable editorOpener = () -> { };
    /** Set by the version adapter: live data for menu readouts. */
    public static HudData liveData;

    private static boolean loaded;

    public static List<HudModule> modules() {
        ensureLoaded();
        return MODULES;
    }

    // ---- rendering ---------------------------------------------------------

    /** Draw every enabled module. Called from the HUD render hook each frame. */
    public static void render(HudGfx g, HudData d, int sw, int sh) {
        ensureLoaded();
        // The editor draws its own copy on top; drawing here too would double it.
        if (editing) {
            return;
        }
        Modules.CpsCounter.update(d);
        if (!visible || !d.inWorld()) {
            return;
        }
        for (HudModule m : MODULES) {
            if (m.enabled) {
                drawModule(g, d, m, sw, sh);
            }
        }
    }

    static boolean drawModule(HudGfx g, HudData d, HudModule m, int sw, int sh) {
        int w = m.width(g, d);
        if (w <= 0) {
            m.drawnW = 0;
            return false;
        }
        int h = m.height(g, d);
        int x = m.resolveX(sw, w);
        int y = m.resolveY(sh, h);
        m.drawnX = x;
        m.drawnY = y;
        m.drawnW = w;
        m.drawnH = h;
        m.draw(g, d, x, y);
        return true;
    }

    // ---- menu API (called reflectively by soul-ui) -------------------------

    public static void toggle() {
        visible = !visible;
        save();
    }

    // ---- PvP features (applied by the version adapter every tick) -----------

    /** {id, name, description}; listed in the menu next to the HUD modules. */
    public static final String[][] FEATURES = {
            {"togglesprint", "Toggle Sprint", "Sprint stays on after one press"},
            {"fullbright", "Fullbright", "See clearly in caves and at night"},
    };
    private static final java.util.Map<String, Boolean> FEATURE_ON = new java.util.HashMap<>();
    /** The player's own brightness, restored when Fullbright is turned off. */
    public static double savedGamma = -1;

    public static boolean feature(String id) {
        ensureLoaded();
        return FEATURE_ON.getOrDefault(id, false);
    }

    private static boolean isFeature(String id) {
        for (String[] f : FEATURES) {
            if (f[0].equals(id)) {
                return true;
            }
        }
        return false;
    }

    public static String[][] moduleInfo() {
        ensureLoaded();
        String[][] out = new String[MODULES.size() + FEATURES.length][];
        for (int i = 0; i < MODULES.size(); i++) {
            HudModule m = MODULES.get(i);
            out[i] = new String[]{m.id, m.name, m.description};
        }
        for (int i = 0; i < FEATURES.length; i++) {
            out[MODULES.size() + i] = FEATURES[i].clone();
        }
        return out;
    }

    public static boolean moduleEnabled(String id) {
        if (isFeature(id)) {
            return feature(id);
        }
        HudModule m = find(id);
        return m != null && m.enabled;
    }

    public static void toggleModule(String id) {
        if (isFeature(id)) {
            FEATURE_ON.put(id, !feature(id));
            save();
            return;
        }
        HudModule m = find(id);
        if (m != null) {
            m.enabled = !m.enabled;
            save();
        }
    }

    public static void openEditor() {
        editorOpener.run();
    }

    public static String accentName() {
        return HudStyle.ACCENT_NAMES[Math.floorMod(HudStyle.accentIndex, HudStyle.ACCENTS.length)];
    }

    public static int accentColor() {
        return HudStyle.accent();
    }

    public static void cycleAccent() {
        HudStyle.accentIndex = Math.floorMod(HudStyle.accentIndex + 1, HudStyle.ACCENTS.length);
        save();
    }

    public static boolean background() {
        return HudStyle.background;
    }

    public static void toggleBackground() {
        HudStyle.background = !HudStyle.background;
        save();
    }

    public static void resetLayout() {
        for (HudModule m : MODULES) {
            m.reset();
        }
        save();
    }

    /** "144 FPS · 100 64 -200 · 42 ms" for the menu's live preview line. */
    public static String readouts() {
        HudData d = liveData;
        if (d == null) {
            return null;
        }
        String line = d.fps() + " FPS";
        if (!d.inWorld()) {
            return line + " · in menu";
        }
        line += " · " + (long) Math.floor(d.x()) + " " + (long) Math.floor(d.y()) + " " + (long) Math.floor(d.z());
        if (d.ping() >= 0) {
            line += " · " + d.ping() + " ms";
        }
        return line;
    }

    private static HudModule find(String id) {
        ensureLoaded();
        for (HudModule m : MODULES) {
            if (m.id.equals(id)) {
                return m;
            }
        }
        return null;
    }

    // ---- persistence -------------------------------------------------------

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("soul-hud.json");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path f = file();
        if (!Files.isRegularFile(f)) {
            return;
        }
        try {
            JsonObject root = GSON.fromJson(new String(Files.readAllBytes(f), StandardCharsets.UTF_8), JsonObject.class);
            if (root == null) {
                return;
            }
            if (root.has("visible")) {
                visible = root.get("visible").getAsBoolean();
            }
            if (root.has("background")) {
                HudStyle.background = root.get("background").getAsBoolean();
            }
            if (root.has("accent")) {
                HudStyle.accentIndex = root.get("accent").getAsInt();
            }
            if (root.has("features")) {
                JsonObject feats = root.getAsJsonObject("features");
                for (String[] feat : FEATURES) {
                    if (feats.has(feat[0])) {
                        FEATURE_ON.put(feat[0], feats.get(feat[0]).getAsBoolean());
                    }
                }
            }
            if (root.has("savedGamma")) {
                savedGamma = root.get("savedGamma").getAsDouble();
            }
            JsonObject mods = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
            for (HudModule m : MODULES) {
                if (!mods.has(m.id)) {
                    continue;
                }
                JsonObject o = mods.getAsJsonObject(m.id);
                if (o.has("enabled")) {
                    m.enabled = o.get("enabled").getAsBoolean();
                }
                if (o.has("x") && o.has("y")) {
                    m.fx = clamp01(o.get("x").getAsFloat());
                    m.fy = clamp01(o.get("y").getAsFloat());
                }
            }
        } catch (Exception e) {
            // A broken file must never stop the game: keep defaults, and
            // set the damaged copy aside so the next save starts clean.
            try {
                Files.move(f, f.resolveSibling("soul-hud.json.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
        }
    }

    public static synchronized void save() {
        JsonObject root = new JsonObject();
        root.addProperty("visible", visible);
        root.addProperty("background", HudStyle.background);
        root.addProperty("accent", HudStyle.accentIndex);
        JsonObject mods = new JsonObject();
        for (HudModule m : MODULES) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.enabled);
            if (!Float.isNaN(m.fx) && !Float.isNaN(m.fy)) {
                o.addProperty("x", m.fx);
                o.addProperty("y", m.fy);
            }
            mods.add(m.id, o);
        }
        root.add("modules", mods);
        JsonObject feats = new JsonObject();
        for (String[] feat : FEATURES) {
            feats.addProperty(feat[0], FEATURE_ON.getOrDefault(feat[0], false));
        }
        root.add("features", feats);
        root.addProperty("savedGamma", savedGamma);
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("soul-hud.json.tmp");
            Files.write(tmp, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.write(f, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
    }

    static float clamp01(float v) {
        return Float.isNaN(v) ? 0f : Math.max(0f, Math.min(1f, v));
    }
}
