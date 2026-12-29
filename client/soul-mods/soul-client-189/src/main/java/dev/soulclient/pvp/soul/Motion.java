package dev.soulclient.pvp.soul;

/** How cosmetics move, as a function of time. The same as cosmetics.js in the launcher. */
public final class Motion {
	private Motion() {
	}

	/** Pictures in sprites.png. */
	static final int SPRITES = 9;
	private static final int BADGES = Item.in("badge").size();

	static double seconds() {
		return (System.currentTimeMillis() % 86_400_000L) / 1000.0;
	}

	/** Beat of one player's wings. The speed changes, so it has to be counted along. */
	static final class Beat {
		double clock = Math.random() * 10;
		float power;
		long last = System.nanoTime();

		void step(float target) {
			long now = System.nanoTime();
			float dt = Math.min(0.1F, (now - last) / 1e9F);
			last = now;
			power += (target - power) * Math.min(1, dt * 4);
			clock += dt * (1 + 0.8 * power);
		}
	}

	/** -1 to 1, times {@code power}. */
	static float wave(Item.Part p, double t, float power) {
		return p.period > 0 ? power * (float) Math.sin(2 * Math.PI * (t / p.period + p.phase)) : 0;
	}

	static float at(float[] base, float[] swing, float[] spin, int axis, float wave, double t) {
		return base[axis] + (swing == null ? 0 : swing[axis] * wave) + (spin == null ? 0 : (float) (spin[axis] * t % 360));
	}

	/** Picture of an animated cape to show now. */
	public static int frame(Item cape) {
		return (int) (System.currentTimeMillis() / Math.max(1, cape.ms) % cape.frames);
	}

	private static double frac(double v) {
		return v - Math.floor(v);
	}

	/**
	 * Where particle i is, as a pure function of time (same as cosmetics.js):
	 * nothing is stored or updated per player. Fills x, y, z, visibility.
	 */
	static void place(Item.Aura a, int i, double t, float[] out) {
		double u = frac(t * a.speed + i * 0.618034);
		double ang = i * 2.399963 + Math.toRadians(a.turn) * t;
		double r = a.r;
		double y = u * a.h;
		double show = Math.min(1, 4 * Math.min(u, 1 - u));
		switch (a.move) {
			case "fall":
				r = a.r * Math.sqrt(frac(i * 0.7548777));
				y = a.h * (1 - u);
				break;
			case "drift":
				u = t * a.speed;
				r = a.r * (0.65 + 0.35 * Math.sin(u * 5 + i * 1.7));
				ang += Math.sin(u * 3 + i) * 1.2;
				y = a.h * (0.5 + 0.45 * Math.sin(u * 4 + i * 2.1));
				show = 0.5 + 0.5 * Math.sin(u * 14 + i * 3.3);
				break;
			case "helix":
				ang = u * 4 * Math.PI + (i & 1) * Math.PI + Math.toRadians(a.turn) * t;
				r = a.r * (1 - 0.45 * u);
				break;
			case "orbit":
				ang = 2 * Math.PI * (i / (double) a.n + t * a.speed * ((i & 1) == 0 ? 1 : -1));
				y = a.h + ((i & 1) == 0 ? 0.35 : -0.35) * Math.sin(ang);
				show = 1;
				break;
			case "burst":
				ang = Math.floor(t * a.speed + i * 0.618034) * 2.1 + i * 2.399963;
				r = a.r * (0.4 + 0.6 * u);
				y = a.h * frac(i * 0.7548777 + Math.floor(t * a.speed + i * 0.618034) * 0.37);
				show = u < 0.35 ? 1 : 0;
				break;
			default:
				r = a.r * (1 - 0.35 * u);
		}
		out[0] = (float) (Math.cos(ang) * r);
		out[1] = (float) y;
		out[2] = (float) (Math.sin(ang) * r);
		out[3] = (float) show;
	}

	public static float badgeU(Item badge, int edge) {
		return (badge.badge + edge) / (float) BADGES;
	}
}
