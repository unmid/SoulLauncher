package dev.soulclient.pvp.soul;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Mc;
import dev.soulclient.pvp.ui.Draw;
import dev.soulclient.pvp.ui.Fonts;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A small box in the corner with Accept and Deny for what Hypixel asks in chat: party, friend and duel requests. Soul friends live in the launcher. */
public final class Invites {
	private Invites() {
	}

	private static final class Card {
		String key;
		String name;
		String text;
		Runnable onYes;
		Runnable onNo;
		long until;
	}

	private static final String WHO = "(?:\\[[^\\]]{1,12}\\] )?(\\w{1,16})";
	// Whole lines: what players write starts with their name and a colon and can't match.
	private static final Pattern PARTY = Pattern.compile("(?m)^" + WHO + " has invited you to join (?:their|(?:\\[[^\\]]{1,12}\\] )?\\w{1,16}'s) party!\\s*$");
	private static final Pattern FRIEND = Pattern.compile("(?m)^Friend request from " + WHO + "\\s*$");
	private static final Pattern DUEL = Pattern.compile("(?m)^" + WHO + " has invited you to ([A-Za-z0-9 ]{2,30}Duels?)!\\s*.*$");

	private static final List<Card> CARDS = new ArrayList<>();
	private static float yesX;
	private static float yesW;
	private static float noX;
	private static float noW;
	private static float btnY;
	private static final float BTN_H = 12;

	public static void hypixel(String line) {
		if (!Cfg.INVITE_BOX.on()) {
			return; // Hypixel's own line in chat can still be clicked
		}
		Matcher m = PARTY.matcher(line);
		if (m.find()) {
			command(m.group(1), "Invites you to a party", "/party accept " + m.group(1), null, 60);
		} else if ((m = FRIEND.matcher(line)).find()) {
			command(m.group(1), "Wants to be friends on Hypixel", "/friend accept " + m.group(1), "/friend deny " + m.group(1), 120);
		} else if ((m = DUEL.matcher(line)).find()) {
			command(m.group(1), "Challenges you to " + m.group(2), "/duel accept " + m.group(1), null, 60);
		}
	}

	private static void command(String name, String text, String yes, String no, int seconds) {
		Card c = new Card();
		c.key = yes;
		c.name = name;
		c.text = text;
		c.onYes = () -> Mc.say(yes);
		c.onNo = () -> {
			if (no != null) {
				Mc.say(no);
			}
		};
		c.until = System.currentTimeMillis() + Math.min(seconds, 30) * 1000L;
		CARDS.removeIf(o -> o.key.equals(c.key));
		CARDS.add(c);
	}

	private static Card now() {
		CARDS.removeIf(c -> System.currentTimeMillis() > c.until);
		return CARDS.isEmpty() ? null : CARDS.get(0);
	}

	private static void answer(boolean yes) {
		if (!CARDS.isEmpty()) {
			Card c = CARDS.remove(0);
			(yes ? c.onYes : c.onNo).run();
		}
	}

	/** In the game without a screen: answered with keys. */
	public static void tick() {
		boolean yes = Mc.yes();
		boolean no = Mc.no();
		if (yes || no) {
			answer(yes);
		}
	}

	public static boolean click(float mx, float my) {
		if (CARDS.isEmpty() || my < btnY || my >= btnY + BTN_H) {
			return false;
		}
		boolean yes = mx >= yesX && mx < yesX + yesW;
		if (yes || mx >= noX && mx < noX + noW) {
			answer(yes);
			return true;
		}
		return false;
	}

	/** mx below 0: no mouse, so the keys are shown instead. */
	public static void render(float screenWidth, float mx, float my) {
		Card c = now();
		if (c == null) {
			btnY = -99;
			return;
		}
		boolean mouse = mx >= 0;
		String yes = mouse ? "Accept" : Mc.yesKey() + " Accept";
		String no = mouse ? "Deny" : Mc.noKey() + " Deny";
		yesW = Fonts.width(yes, 6.5f, Fonts.MEDIUM) + 10;
		noW = Fonts.width(no, 6.5f, Fonts.MEDIUM) + 10;
		String name = CARDS.size() > 1 ? c.name + "  +" + (CARDS.size() - 1) : c.name;
		float w = Math.max(yesW + noW + 4, Math.max(Fonts.width(name, 7.5f, Fonts.SEMI), Fonts.width(c.text, 6.5f, Fonts.MEDIUM))) + 14;
		// Top right corner, out of the way of the fight.
		float x = screenWidth - w - 6;
		float y = 6;
		Draw.round(x, y, w, 39, 4, 0xD9131214);
		Draw.rect(x, y + 4, 1.5f, 31, 0xFFEDB94A);
		Fonts.left(name, x + 7, y + 8, 7.5f, Fonts.SEMI, 0xFFFFFFFF);
		Fonts.left(c.text, x + 7, y + 17, 6.5f, Fonts.MEDIUM, 0xFFB0B0B0);
		btnY = y + 23.5f;
		yesX = x + 7;
		noX = yesX + yesW + 4;
		button(yes, yesX, yesW, true, mx, my);
		button(no, noX, noW, false, mx, my);
	}

	private static void button(String s, float x, float w, boolean strong, float mx, float my) {
		boolean over = mx >= x && mx < x + w && my >= btnY && my < btnY + BTN_H;
		Draw.round(x, btnY, w, BTN_H, 3, strong ? over ? 0xFFFFD773 : 0xFFEDB94A : over ? 0x40FFFFFF : 0x22FFFFFF);
		Fonts.center(s, x + w / 2, btnY + BTN_H / 2, 6.5f, Fonts.MEDIUM, strong ? 0xFF0C0C0C : 0xFFFFFFFF);
	}
}
