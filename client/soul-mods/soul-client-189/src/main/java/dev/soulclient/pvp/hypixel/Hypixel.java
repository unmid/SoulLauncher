package dev.soulclient.pvp.hypixel;

import dev.soulclient.pvp.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;

import java.util.regex.Pattern;

/** Hypixel conveniences. Only things that read chat or send a command you clicked; nothing plays for you. */
public final class Hypixel {
	private Hypixel() {
	}

	/** Column title, then pairs of button label and /play mode. */
	public static final String[][] GAMES = {
			{"Bed Wars", "Solo", "bedwars_eight_one", "Doubles", "bedwars_eight_two", "3v3v3v3", "bedwars_four_three", "4v4v4v4", "bedwars_four_four", "4v4", "bedwars_two_four"},
			{"SkyWars", "Solo Normal", "solo_normal", "Solo Insane", "solo_insane", "Teams Normal", "teams_normal", "Teams Insane", "teams_insane"},
			{"Duels", "Classic", "duels_classic_duel", "Sumo", "duels_sumo_duel", "Bridge", "duels_bridge_duel", "UHC", "duels_uhc_duel", "SkyWars", "duels_sw_duel"},
			{"More", "Murder Mystery", "murder_classic", "Build Battle", "build_battle_solo_normal", "TNT Run", "tnt_tntrun", "Mini Walls", "arcade_mini_walls", "Party Games", "arcade_party_games_1"},
	};

	// Lines Hypixel prints once in the end-of-game summary. Anchored, so nobody can trigger them by chatting.
	private static final Pattern GAME_OVER = Pattern.compile(
			"^\\s*(1st Killer - .*|1st Place - .*|Winner: .*|Winners: .*|Winner #1 .*|Top Seeker: .*|Winning Team( -|:) .*|.+ WINNER!\\s*|Sumo Duel - .*)$");
	private static final Pattern LOBBY = Pattern.compile(
			"^(>>> )?\\[MVP\\+\\+?\\] \\w{1,16} (joined|slid into|spooked into) the lobby!( <<<)?$|^\\[Mystery Box\\] .*|^\\S+ \\w{1,16} found an? .* Mystery Box!$|^.{0,24} found an? .*Mystery Box!$");
	private static final Pattern ADS = Pattern.compile("(?i)^.*(store\\.hypixel\\.net|\\bsale\\b.*hypixel store).*$");

	private static int ggIn = -1;
	private static long lastGg;

	public static boolean online() {
		ServerListEntry s = Minecraft.getInstance().getCurrentServerEntry();
		if (s == null || s.ip == null || Minecraft.getInstance().isIntegratedServerRunning()) {
			return false;
		}
		String host = s.ip.toLowerCase().split(":")[0];
		return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
	}

	/** Sees every server chat line, without color codes. Returns true to hide it. */
	public static boolean onChat(String line) {
		if (!online()) {
			return false;
		}
		if (Cfg.AUTO_GG.on() && isGameOver(line) && System.currentTimeMillis() - lastGg > 20_000) {
			lastGg = System.currentTimeMillis();
			ggIn = 20;
		}
		return Cfg.HIDE_LOBBY.on() && isLobbySpam(line) || Cfg.HIDE_ADS.on() && ADS.matcher(line).matches() && !line.contains(": ");
	}

	static boolean isGameOver(String line) {
		return GAME_OVER.matcher(line).matches();
	}

	static boolean isLobbySpam(String line) {
		return LOBBY.matcher(line.trim()).matches();
	}

	public static void tick() {
		if (ggIn >= 0 && --ggIn < 0 && online() && Minecraft.getInstance().player != null) {
			Minecraft.getInstance().player.sendChat("/ac gg");
		}
	}
}
