package dev.soulclient.pvp.hypixel;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.soul.Invites;

import java.util.regex.Pattern;

/** Hypixel conveniences. Only things that read chat or send a command you clicked; nothing plays for you. */
public final class Hypixel {
	private Hypixel() {
	}

	/** Column title, then pairs of button label and /play mode. */
	public static final String[][] GAMES = {
			{"Bed Wars", "Solo", "bedwars_eight_one", "Doubles", "bedwars_eight_two", "3v3v3v3", "bedwars_four_three", "4v4v4v4", "bedwars_four_four", "4v4", "bedwars_two_four", "Castle", "bedwars_castle"},
			{"SkyWars", "Solo Normal", "solo_normal", "Solo Insane", "solo_insane", "Teams Normal", "teams_normal", "Teams Insane", "teams_insane", "Blitz SG", "blitz_solo_normal", "The Pit", "pit"},
			{"Duels", "Classic", "duels_classic_duel", "Sumo", "duels_sumo_duel", "Bridge", "duels_bridge_duel", "UHC", "duels_uhc_duel", "SkyWars", "duels_sw_duel", "Boxing", "duels_boxing_duel"},
			{"More", "Murder Mystery", "murder_classic", "Build Battle", "build_battle_solo_normal", "TNT Run", "tnt_tntrun", "Mini Walls", "arcade_mini_walls", "Party Games", "arcade_party_games_1", "Zombies", "arcade_zombies_dead_end"},
	};

	// Lines Hypixel prints once in the end-of-game summary. Anchored, so nobody can trigger them by chatting.
	private static final Pattern GAME_OVER = Pattern.compile(
			"^\\s*(1st Killer - .*|1st Place - .*|Winner: .*|Winners: .*|Winner #1 .*|Top Seeker: .*|Winning Team( -|:) .*|.+ WINNER!\\s*|Sumo Duel - .*)$");
	private static final Pattern LOBBY = Pattern.compile(
			"^(>>> )?\\[MVP\\+\\+?\\] \\w{1,16} (joined|slid into|spooked into) the lobby!( <<<)?$|^\\[Mystery Box\\] .*|^\\S+ \\w{1,16} found an? .* Mystery Box!$|^.{0,24} found an? .*Mystery Box!$");
	private static final Pattern ADS = Pattern.compile("(?i)^.*(store\\.hypixel\\.net|\\bsale\\b.*hypixel store).*$");

	private static final Pattern FRIENDS = Pattern.compile("^(Friend|Guild) > \\w{1,16} (joined|left)\\.$");

	/** The last /play command, for Play Again. */
	private static String lastPlay;
	private static int ggIn = -1;
	private static long lastGg;

	public static boolean online() {
		String host = Mc.server().toLowerCase().split(":")[0];
		return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
	}

	/** Sees every server chat line, without color codes. Returns true to hide it. */
	public static boolean onChat(String line) {
		if (!online()) {
			return false;
		}
		Invites.hypixel(line);
		if (isGameOver(line)) {
			Game.over();
		}
		if (Cfg.AUTO_GG.on() && isGameOver(line) && System.currentTimeMillis() - lastGg > 20_000) {
			lastGg = System.currentTimeMillis();
			ggIn = 20;
		}
		return Cfg.HIDE_LOBBY.on() && isLobbySpam(line) || Cfg.HIDE_FRIEND_JOINS.on() && FRIENDS.matcher(line.trim()).matches() || Cfg.HIDE_ADS.on() && ADS.matcher(line).matches() && !line.contains(": ");
	}

	/** Everything we send, typed or clicked. */
	public static void said(String message) {
		if (message.startsWith("/play ") && online()) {
			lastPlay = message;
		}
	}

	public static String lastPlay() {
		return lastPlay;
	}

	public static void playAgain() {
		if (lastPlay != null && online()) {
			Mc.say(lastPlay);
		}
	}

	static boolean isGameOver(String line) {
		return GAME_OVER.matcher(line).matches();
	}

	static boolean isLobbySpam(String line) {
		return LOBBY.matcher(line.trim()).matches();
	}

	public static void tick() {
		if (ggIn >= 0 && --ggIn < 0 && online()) {
			Mc.say("/ac gg");
		}
	}
}
