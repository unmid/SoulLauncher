package dev.soulclient.pvp.hud;

import dev.soulclient.hud.core.HudGfx;
import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.ui.Draw;
import dev.soulclient.pvp.ui.Fonts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.item.ItemStack;

/** Draws HUD modules with the Soul look (rounded glass, smooth font) or with Minecraft's font. */
public final class McGfx implements HudGfx {
	public static final McGfx INSTANCE = new McGfx();
	private static final float SIZE = 8;

	private McGfx() {
	}

	@Override
	public void fill(int x1, int y1, int x2, int y2, int argb) {
		Draw.rect(x1, y1, x2 - x1, y2 - y1, argb);
	}

	@Override
	public void box(int x1, int y1, int x2, int y2, int argb) {
		Draw.round(x1, y1, x2 - x1, y2 - y1, 2, argb);
	}

	@Override
	public void text(String s, int x, int y, int argb, boolean shadow) {
		if (!Cfg.SMOOTH_FONT.on()) {
			Draw.beginText();
			Minecraft.getInstance().textRenderer.draw(s, x, y, argb, shadow);
			GlStateManager.color4f(1, 1, 1, 1);
			return;
		}
		if (shadow) {
			Fonts.left(s, x + 0.6f, y + 4.6f, SIZE, Fonts.MEDIUM, (argb >>> 24) * 7 / 10 << 24);
		}
		Fonts.left(s, x, y + 4, SIZE, Fonts.MEDIUM, argb);
	}

	@Override
	public int width(String s) {
		return Cfg.SMOOTH_FONT.on() ? (int) Math.ceil(Fonts.width(s, SIZE, Fonts.MEDIUM)) : Minecraft.getInstance().textRenderer.getWidth(s);
	}

	@Override
	public boolean armorItem(int slot, int x, int y) {
		return Minecraft.getInstance().player != null && item(McData.armor(slot), x, y);
	}

	static boolean item(ItemStack s, int x, int y) {
		if (s == null) {
			return false;
		}
		Lighting.turnOnGui();
		GlStateManager.enableDepthTest();
		GlStateManager.enableRescaleNormal();
		Minecraft.getInstance().getItemRenderer().renderGuiItem(s, x, y);
		GlStateManager.disableRescaleNormal();
		Lighting.turnOff();
		GlStateManager.disableDepthTest();
		GlStateManager.color4f(1, 1, 1, 1);
		return true;
	}
}
