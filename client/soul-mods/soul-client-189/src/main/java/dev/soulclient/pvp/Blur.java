package dev.soulclient.pvp;

import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;

/** Motion blur: a bit of the previous picture stays in the next. The same amount at any FPS; the HUD stays sharp. */
public final class Blur {
	private Blur() {
	}

	private static int texture;
	private static int width;
	private static int height;
	private static long last;
	private static Object world;

	/** The world is drawn, the HUD isn't yet. */
	public static void apply() {
		double strength = Cfg.MOTION_BLUR.get() / 100;
		if (strength <= 0) {
			return;
		}
		long now = System.nanoTime();
		double dt = (now - last) / 1e9;
		last = now;
		boolean fresh = dt > 0.25 || world != Mc.world();
		world = Mc.world();
		if (texture == 0 || width != Mc.width() || height != Mc.height()) {
			fresh = true;
			width = Mc.width();
			height = Mc.height();
			if (texture == 0) {
				texture = TextureUtil.genTextures();
			}
			GlStateManager.bindTexture(texture);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, width, height, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
		}
		if (!fresh) {
			blend((float) Math.pow(strength, dt * 60));
		}
		GlStateManager.bindTexture(texture);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
	}

	private static void blend(float alpha) {
		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.pushMatrix();
		GlStateManager.loadIdentity();
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.pushMatrix();
		GlStateManager.loadIdentity();
		GlStateManager.disableDepthTest();
		GlStateManager.depthMask(false);
		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.disableAlphaTest();
		GlStateManager.disableCull();
		GlStateManager.enableTexture();
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
		GlStateManager.color4f(1, 1, 1, 1);
		GlStateManager.bindTexture(texture);
		int a = Math.round(alpha * 255);
		BufferBuilder b = Tesselator.getInstance().getBuffer();
		b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		b.vertex(-1, -1, 0).texture(0, 0).color(255, 255, 255, a).nextVertex();
		b.vertex(1, -1, 0).texture(1, 0).color(255, 255, 255, a).nextVertex();
		b.vertex(1, 1, 0).texture(1, 1).color(255, 255, 255, a).nextVertex();
		b.vertex(-1, 1, 0).texture(0, 1).color(255, 255, 255, a).nextVertex();
		Tesselator.getInstance().end();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
		GlStateManager.disableBlend();
		GlStateManager.enableCull();
		GlStateManager.enableAlphaTest();
		GlStateManager.depthMask(true);
		GlStateManager.enableDepthTest();
		GlStateManager.popMatrix();
		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.popMatrix();
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
	}
}
