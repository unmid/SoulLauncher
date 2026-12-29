package dev.soulclient.pvp.soul;

import dev.soulclient.pvp.ui.Draw;
import dev.soulclient.pvp.ui.Fonts;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Small notes at the top of the screen: answers to what was clicked in the game. */
public final class Toasts {
	private Toasts() {
	}

	private static final long SHOWN_MS = 4500;
	private static final Queue<String[]> WAITING = new ConcurrentLinkedQueue<>();
	private static String[] now;
	private static long since;

	public static void add(String title, String text) {
		if (WAITING.size() < 5) {
			WAITING.add(new String[]{title, text == null ? "" : text});
		}
	}

	public static void render(float screenWidth) {
		long t = System.currentTimeMillis();
		if (now == null || t - since > SHOWN_MS) {
			now = WAITING.poll();
			since = t;
			if (now == null) {
				return;
			}
		}
		float a = Math.min(1, Math.min(t - since, SHOWN_MS - (t - since)) / 180f);
		float w = Math.max(Fonts.width(now[0], 8, Fonts.SEMI), Fonts.width(now[1], 7, Fonts.MEDIUM)) + 20;
		float h = now[1].isEmpty() ? 18 : 27;
		float x = (screenWidth - w) / 2;
		float y = 8 - (1 - a) * 6;
		Draw.round(x, y, w, h, 3, Draw.alpha(0xE6101010, a));
		Fonts.center(now[0], x + w / 2, y + 9, 8, Fonts.SEMI, Draw.alpha(0xFFFFFFFF, a));
		if (!now[1].isEmpty()) {
			Fonts.center(now[1], x + w / 2, y + 19, 7, Fonts.MEDIUM, Draw.alpha(0xFFB0B0B0, a));
		}
	}
}
