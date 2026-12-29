package dev.soulclient.pvp.hypixel;

import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.soul.Link;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads game, map and score from the scoreboard everybody sees, and notices how a game ends. */
public final class Game {
	private Game() {
	}

	private static final Pattern PAIR = Pattern.compile("^([A-Za-z][A-Za-z .'/]{1,22}): ?(\\S.{0,30})$");
	private static final Pattern SCORE = Pattern.compile("(?i).*(kill|bed|win|streak|assist|death|score|goal|round|point|damage|hits|wave|floor).*");
	private static final Pattern WAITING = Pattern.compile("(?i)^(starting in .*|waiting.*|players: ?\\d+/\\d+)$");
	private static final Pattern WON = Pattern.compile("(?i).*(victory|you won|you win|winner!).*");
	private static final Pattern LOST = Pattern.compile("(?i).*(defeat|game over|you lost).*");

	private static Object world;
	private static String name = "";
	private static String map = "";
	private static List<String> lines = Collections.emptyList();
	private static String server = "";
	private static long startedAt;
	private static boolean out;
	private static String result = "";
	private static int endIn = -1;
	private static boolean told;
	private static int ticks;

	// this session
	private static int games;
	private static int wins;
	private static int losses;
	private static int streak;
	private static int kills;

	/** "Bed Wars", or empty. */
	public static String name() {
		return name;
	}

	/** Only known during a game. */
	public static String map() {
		return map;
	}

	public static List<String> lines() {
		return lines;
	}

	public static String session() {
		return games == 0 ? null : wins + "W " + losses + "L" + (kills > 0 ? "  " + kills + " kills" : "") + (streak > 1 ? "  streak " + streak : "");
	}

	public static long startedAt() {
		return startedAt;
	}

	public static void tick() {
		if (Mc.world() != world) {
			leave();
			world = Mc.world();
			server = Mc.server();
			name = "";
			map = "";
			lines = Collections.emptyList();
			startedAt = 0;
			out = false;
			result = "";
			endIn = -1;
			told = false;
		}
		if (endIn >= 0 && --endIn < 0) {
			finish();
		}
		if (++ticks % 10 == 0) {
			List<String> board = Mc.sidebar();
			if (!board.isEmpty()) {
				List<String> text = new ArrayList<>();
				for (String line : board.subList(1, board.size())) {
					text.add(clean(line));
				}
				read(clean(board.get(0)), text);
			}
		}
	}

	/** Colors and the odd symbols servers use as invisible fillers are dropped. */
	static String clean(String s) {
		return s.replaceAll("\u00a7.", "").replaceAll("[^\\x20-\\x7e]", "").trim();
	}

	static void read(String title, List<String> text) {
		if (!title.isEmpty()) {
			name = title(title);
		}
		List<String> found = new ArrayList<>();
		boolean waiting = false;
		for (String line : text) {
			waiting |= WAITING.matcher(line).matches();
			Matcher m = PAIR.matcher(line);
			if (!m.matches()) {
				continue;
			}
			if (m.group(1).equalsIgnoreCase("map")) {
				map = m.group(2);
			} else if (SCORE.matcher(m.group(1)).matches() && found.size() < 6) {
				found.add(m.group(1) + ": " + m.group(2));
			}
		}
		if (!found.isEmpty() || !told) {
			lines = found;
		}
		if (!map.isEmpty() && !waiting && startedAt == 0) {
			startedAt = System.currentTimeMillis();
		}
	}

	/** "BED WARS" to "Bed Wars", "SKYWARS" to "SkyWars" */
	private static String title(String s) {
		if (s.equalsIgnoreCase("skywars")) {
			return "SkyWars";
		}
		if (s.length() > 32) {
			s = s.substring(0, 32);
		}
		if (!s.equals(s.toUpperCase(Locale.ROOT)) || s.length() < 4) {
			return s;
		}
		StringBuilder b = new StringBuilder();
		for (String w : s.toLowerCase(Locale.ROOT).split(" +")) {
			b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}

	/** Big text in the middle of the screen. */
	public static void onTitle(String title, String subtitle) {
		String s = clean((title == null ? "" : title) + " " + (subtitle == null ? "" : subtitle));
		if (startedAt == 0 || told) {
			return;
		}
		if (WON.matcher(s).matches()) {
			result = "won";
			over();
		} else if (LOST.matcher(s).matches()) {
			result = "lost";
			over();
		} else if (s.toLowerCase(Locale.ROOT).contains("spectator")) {
			out = true;
		}
	}

	/** The end-of-game summary or the last title came; a moment later all numbers are in. */
	public static void over() {
		if (startedAt != 0 && endIn < 0 && !told) {
			endIn = 40;
		}
	}

	private static void leave() {
		if (startedAt != 0 && !told && (endIn >= 0 || out || System.currentTimeMillis() - startedAt > 60_000)) {
			if (result.isEmpty() && out) {
				result = "lost";
			}
			finish();
		}
	}

	private static void finish() {
		told = true;
		endIn = -1;
		games++;
		if (result.equals("won")) {
			wins++;
			streak++;
		} else if (result.equals("lost")) {
			losses++;
			streak = 0;
		}
		Link.Played p = new Link.Played();
		p.server = server;
		p.game = name;
		p.map = map;
		p.result = result;
		p.lines = lines;
		p.minutes = (int) ((System.currentTimeMillis() - startedAt) / 60_000);
		for (String l : lines) {
			Matcher m = Pattern.compile("(?i)(?:final )?kills: ?(\\d{1,3}).*").matcher(l);
			kills += m.matches() ? Integer.parseInt(m.group(1)) : 0;
		}
		Link.played(p);
	}
}
