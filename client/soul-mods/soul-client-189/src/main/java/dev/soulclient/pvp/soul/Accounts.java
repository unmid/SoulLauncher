package dev.soulclient.pvp.soul;

import dev.soulclient.pvp.Mc;

/** Plays on as another account from the launcher, without a restart. Only on the home screen. */
public final class Accounts {
	private Accounts() {
	}

	/** name, uuid, token, "microsoft" or "offline" */
	private static volatile String[] next;
	private static volatile String asked;
	private static long askedAt;

	public static void ask(String id) {
		asked = id;
		askedAt = System.currentTimeMillis();
		Link.act("switch", "account", id);
	}

	/** Account we are waiting for, or null. */
	public static String asked() {
		return asked != null && System.currentTimeMillis() - askedAt < 20_000 ? asked : null;
	}

	static void failed() {
		asked = null;
	}

	static void use(String... session) {
		next = session;
		asked = null;
	}

	/** Called every frame of the home screen. True when somebody else is playing now. */
	public static boolean apply() {
		String[] s = next;
		if (s == null || Mc.inGame()) {
			return false;
		}
		next = null;
		Mc.playAs(s[0], s[1], s[2], s[3].equals("microsoft"));
		return true;
	}
}
