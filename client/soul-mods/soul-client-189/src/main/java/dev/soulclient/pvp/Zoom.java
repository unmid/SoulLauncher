package dev.soulclient.pvp;

import net.minecraft.client.Minecraft;

/** Hold-to-zoom with an eased transition. */
public final class Zoom {
	private Zoom() {
	}

	private static float amount = 1;
	private static float extra = 1;
	private static long last;

	public static boolean active() {
		return SoulPvp.ZOOM_KEY.isPressed() && Minecraft.getInstance().screen == null;
	}

	/** How many times closer the view is right now; called once per frame. */
	public static float factor() {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - last) / 1e9f);
		last = now;
		if (!active()) {
			extra = 1;
		}
		float want = active() ? (float) Cfg.ZOOM.get() * extra : 1;
		amount += (want - amount) * Math.min(1, dt * 18);
		if (Math.abs(amount - want) < 0.01f) {
			amount = want;
		}
		return amount;
	}

	/** Mouse sensitivity that keeps aiming steady while zoomed in. */
	public static float sensitivity(float setting) {
		if (amount == 1) {
			return setting;
		}
		// The game uses (0.6 s + 0.2)^3, so divide that by the zoom.
		float f = (setting * 0.6f + 0.2f) / (float) Math.cbrt(amount);
		return (f - 0.2f) / 0.6f;
	}

	/** Returns true when the wheel was used for zooming instead of the hotbar. */
	public static boolean scroll(int amount) {
		if (!active()) {
			return false;
		}
		extra = Math.max(0.5f, Math.min(5, extra * (amount > 0 ? 1.2f : 1 / 1.2f)));
		return true;
	}
}
