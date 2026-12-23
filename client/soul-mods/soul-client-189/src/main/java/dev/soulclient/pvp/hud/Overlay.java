package dev.soulclient.pvp.hud;

import com.google.common.collect.Lists;
import dev.soulclient.hud.core.HudStyle;
import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.ui.Draw;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.HitResult;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/** Replacements for vanilla overlays: crosshair, scoreboard and block outline. */
public final class Overlay {
	private Overlay() {
	}

	/** Set when vanilla would have drawn its crosshair this frame and ours should appear instead. */
	public static boolean crosshairDue;

	private static final int[] CROSSHAIR = {0xFFFFFFFF, 0xFF55E0FF, 0xFF55FF7F, 0xFFFFE14D, 0xFFFF5CD6};

	public static void crosshair(Minecraft mc, int w, int h) {
		if (!crosshairDue) {
			return;
		}
		crosshairDue = false;
		int c = mc.targetEntity != null ? 0xFFFF4D4D : CROSSHAIR[Cfg.CROSSHAIR_COLOR.index()];
		// Sizes are in physical pixels times half the GUI scale, so thin lines stay sharp.
		float px = Math.max(1, Math.round(Draw.scale() / 2)) / Draw.scale();
		float cx = Math.round(w * Draw.scale() / 2f) / Draw.scale();
		float cy = Math.round(h * Draw.scale() / 2f) / Draw.scale();
		float size = (float) Cfg.CROSSHAIR_SIZE.get() * px * 1.6f;
		float gap = (float) Cfg.CROSSHAIR_GAP.get() * px;
		switch (Cfg.CROSSHAIR.index()) {
			case 2:
				Draw.circle(cx, cy, Math.max(px, size * 0.3f), c);
				break;
			case 3:
				Draw.ring(cx - size, cy - size, size * 2, size * 2, size, px, c);
				Draw.circle(cx, cy, px, c);
				break;
			default:
				bar(cx - gap - size, cy - px / 2, size, px, c);
				bar(cx + gap, cy - px / 2, size, px, c);
				bar(cx - px / 2, cy + gap, px, size, c);
				if (Cfg.CROSSHAIR.index() != 4) {
					bar(cx - px / 2, cy - gap - size, px, size, c);
				}
		}
	}

	private static void bar(float x, float y, float w, float h, int c) {
		float o = 1 / Draw.scale();
		Draw.rect(x - o, y - o, w + 2 * o, h + 2 * o, 0x66000000);
		Draw.rect(x, y, w, h, c);
	}

	public static void scoreboard(ScoreboardObjective objective, int sw, int sh) {
		Scoreboard board = objective.getScoreboard();
		List<ScoreboardScore> scores = new ArrayList<>();
		for (ScoreboardScore s : board.getScores(objective)) {
			if (s.getOwner() != null && !s.getOwner().startsWith("#")) {
				scores.add(s);
			}
		}
		if (scores.size() > 15) {
			scores = scores.subList(scores.size() - 15, scores.size());
		}
		TextRenderer tr = Minecraft.getInstance().textRenderer;
		String title = objective.getDisplayName();
		List<String> lines = new ArrayList<>();
		int w = tr.getWidth(title);
		for (ScoreboardScore s : Lists.reverse(scores)) {
			String line = Team.getMemberDisplayName(board.getTeamOfMember(s.getOwner()), s.getOwner());
			lines.add(line);
			w = Math.max(w, tr.getWidth(line));
		}
		int pad = 5;
		int h = lines.size() * 9 + 14 + pad;
		int x = sw - w - pad * 2 - 3;
		int y = (sh - h) / 2;
		Draw.round(x, y, w + pad * 2, h, 2, HudStyle.BG);
		Draw.beginText();
		tr.draw(title, x + pad + (w - tr.getWidth(title)) / 2f, y + 3, 0xFFFFFFFF, true);
		int ly = y + 16;
		for (String line : lines) {
			tr.draw(line, x + pad, ly, 0xFFFFFFFF, true);
			ly += 9;
		}
		GlStateManager.color4f(1, 1, 1, 1);
	}

	public static void blockOutline(World world, PlayerEntity camera, HitResult hit, float tickDelta) {
		int style = Cfg.BLOCK_OUTLINE.index();
		if (style == 5 || hit.type != HitResult.Type.BLOCK) {
			return;
		}
		int c = style == 1 ? 0xFFFFFF : style == 2 ? HudStyle.accent() : style == 3 ? 0
				: java.awt.Color.HSBtoRGB(System.currentTimeMillis() % 4000 / 4000f, 0.7f, 1);
		BlockPos pos = hit.getPos();
		Block block = world.getBlockState(pos).getBlock();
		if (block.getMaterial() == Material.AIR || !world.getWorldBorder().contains(pos)) {
			return;
		}
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
		GlStateManager.color4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 0.9f);
		GL11.glLineWidth((float) Cfg.OUTLINE_WIDTH.get());
		GlStateManager.disableTexture();
		GlStateManager.depthMask(false);
		block.updateShape(world, pos);
		double x = camera.prevX + (camera.x - camera.prevX) * tickDelta;
		double y = camera.prevY + (camera.y - camera.prevY) * tickDelta;
		double z = camera.prevZ + (camera.z - camera.prevZ) * tickDelta;
		WorldRenderer.renderOutlineShape(block.getOutlineShape(world, pos).grown(0.002, 0.002, 0.002).moved(-x, -y, -z));
		GlStateManager.depthMask(true);
		GlStateManager.enableTexture();
		GlStateManager.disableBlend();
		GlStateManager.color4f(1, 1, 1, 1);
	}
}
