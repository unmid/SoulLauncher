package dev.soulclient.pvp;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Pattern;

/** Small helps for reading chat. Only changes what you see. */
public final class Chat {
	private Chat() {
	}

	private static String last = "";
	private static long lastAt;
	private static int count;
	private static int id = 0x50000000;

	/** Number for the next line; the same one replaces the line above. */
	public static int id() {
		return id;
	}

	public static Text show(Text message) {
		String plain = message.getString().replaceAll("\u00a7.", "");
		long now = System.currentTimeMillis();
		if (Cfg.CHAT_COMPACT.on() && !plain.trim().isEmpty() && plain.equals(last) && now - lastAt < 60_000) {
			count++;
		} else {
			count = 1;
			id++;
		}
		last = plain;
		lastAt = now;
		mention(plain);
		if (count == 1 && !Cfg.CHAT_TIME.on()) {
			return message;
		}
		Text out = new LiteralText(Cfg.CHAT_TIME.on() ? "\u00a78" + new SimpleDateFormat("HH:mm").format(new Date()) + "\u00a7r " : "");
		out.append(message);
		if (count > 1) {
			out.append(new LiteralText(" \u00a77(x" + count + ")"));
		}
		return out;
	}

	private static void mention(String plain) {
		Minecraft mc = Minecraft.getInstance();
		int said = plain.indexOf(": ");
		if (!Cfg.CHAT_MENTION.on() || mc.player == null || said < 0 || count > 1) {
			return;
		}
		String me = "\\b" + Pattern.quote(mc.getSession().getUsername()) + "\\b";
		if (Pattern.compile(me, Pattern.CASE_INSENSITIVE).matcher(plain.substring(said)).find() && !Pattern.compile(me).matcher(plain.substring(0, said)).find()) {
			mc.getSoundManager().play(SimpleSoundInstance.of(new Identifier("random.orb"), 1.0F));
		}
	}
}
