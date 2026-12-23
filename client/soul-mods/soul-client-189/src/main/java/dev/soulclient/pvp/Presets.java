package dev.soulclient.pvp;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;

/** One-click video settings. Only touches Minecraft's own options, so everything stays adjustable afterwards. */
public enum Presets {
	MAX_FPS("Max FPS", "Shortest view, fast graphics", 4, false, 0, 2, 0, 0, false),
	BALANCED("Balanced", "Good looks at high FPS", 8, false, 1, 1, 0, 2, false),
	QUALITY("Quality", "Fancy graphics, longer view", 12, true, 2, 0, 1, 4, true);

	public final String title;
	public final String desc;
	private final int distance;
	private final boolean fancy;
	private final int smoothLighting;
	private final int particles;
	private final int clouds;
	private final int mipmaps;
	private final boolean shadows;

	Presets(String title, String desc, int distance, boolean fancy, int smoothLighting, int particles, int clouds, int mipmaps, boolean shadows) {
		this.title = title;
		this.desc = desc;
		this.distance = distance;
		this.fancy = fancy;
		this.smoothLighting = smoothLighting;
		this.particles = particles;
		this.clouds = clouds;
		this.mipmaps = mipmaps;
		this.shadows = shadows;
	}

	public boolean active() {
		GameOptions o = Minecraft.getInstance().options;
		return o.viewDistance == distance && o.fancyGraphics == fancy && o.ambientOcclusion == smoothLighting
				&& o.particles == particles && o.cloudRenderMode == clouds && o.entityShadows == shadows;
	}

	public void apply() {
		Minecraft mc = Minecraft.getInstance();
		GameOptions o = mc.options;
		o.viewDistance = distance;
		o.fancyGraphics = fancy;
		o.ambientOcclusion = smoothLighting;
		o.particles = particles;
		o.cloudRenderMode = clouds;
		o.entityShadows = shadows;
		o.vsync = false;
		o.fpsLimit = (int) GameOptions.Option.FRAMERATE_LIMIT.getMax();
		org.lwjgl.opengl.Display.setVSyncEnabled(false);
		if (o.mipmapLevels != mipmaps) {
			o.set(GameOptions.Option.MIPMAP_LEVELS, mipmaps);
		}
		o.save();
		if (mc.worldRenderer != null && mc.world != null) {
			mc.worldRenderer.reload();
		}
	}
}
