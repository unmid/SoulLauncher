package dev.soulclient.pvp.soul;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.SoulPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.EntityRenderLayer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Draws cosmetics on players. Models are compiled once into display lists, so a full lobby stays cheap. */
public final class Wear implements EntityRenderLayer<ClientPlayerEntity> {
	private static final float PX = 0.0625F;
	private final PlayerRenderer parent;

	public Wear(PlayerRenderer parent) {
		this.parent = parent;
	}

	public static Look look(ClientPlayerEntity e) {
		Minecraft mc = Minecraft.getInstance();
		return Look.on(e.isInvisible(), e == mc.player || e instanceof Doll, e.getUuid(), mc.getCamera() == null ? Double.MAX_VALUE : e.squaredDistanceTo(mc.getCamera()));
	}

	@Override
	public boolean colorsWhenDamaged() {
		return false;
	}

	@Override
	public void render(ClientPlayerEntity e, float walk, float walkSpeed, float tickDelta, float bob, float yaw, float pitch, float scale) {
		Look look = look(e);
		ItemStack helmet = e.getArmor(3);
		boolean block = helmet != null && (helmet.getItem() instanceof BlockItem || helmet.getItem() == Items.SKULL);
		if (look.hat != null && !block) {
			model(e, look.hat, helmet != null, walkSpeed);
		}
		if (look.face != null && !block) {
			model(e, look.face, helmet != null, walkSpeed);
		}
		if (look.back != null) {
			model(e, look.back, e.getArmor(2) != null, walkSpeed);
		}
	}

	private static final Map<ClientPlayerEntity, Motion.Beat> BEATS = new WeakHashMap<>();

	private void model(ClientPlayerEntity e, Item item, boolean overArmor, float walkSpeed) {
		boolean head = item.model.at.equals("head");
		GlStateManager.pushMatrix();
		if (e.isSneaking()) {
			GlStateManager.translatef(0, 0.2F, 0);
		}
		(head ? parent.getModel().head : parent.getModel().body).transform(PX);
		// From Minecraft's upside-down model space to ours: y up, face towards +z.
		GlStateManager.rotatef(180, 1, 0, 0);
		GlStateManager.scalef(PX, PX, PX);
		if (overArmor) {
			if (head) {
				GlStateManager.translatef(0, -0.4F, 0);
				GlStateManager.scalef(1.12F, 1.12F, 1.12F);
			} else {
				GlStateManager.translatef(0, 0, -1);
			}
		}
		GlStateManager.disableTexture();
		double t = Motion.seconds();
		float power = 1;
		if (item.model.flap) {
			Motion.Beat b = BEATS.computeIfAbsent(e, k -> new Motion.Beat());
			b.step(e.onGround ? Math.min(1, walkSpeed) : 1);
			t = b.clock;
			power = 0.85F + 0.35F * b.power;
		}
		for (Item.Part p : item.model.parts) {
			part(item.model, p, t, power);
		}
		GlStateManager.enableTexture();
		GlStateManager.popMatrix();
		// The lists set colors behind the state cache's back.
		GL11.glColor4f(1, 1, 1, 1);
		GlStateManager.clearColor();
		GlStateManager.color4f(1, 1, 1, 1);
	}

	/** Same motion as cosmetics.js in the launcher. */
	private static void part(Item.Model m, Item.Part p, double t, float power) {
		float wave = Motion.wave(p, t, power);
		GlStateManager.pushMatrix();
		GlStateManager.translatef(Motion.at(p.pivot, p.move, null, 0, wave, t), Motion.at(p.pivot, p.move, null, 1, wave, t), Motion.at(p.pivot, p.move, null, 2, wave, t));
		GlStateManager.rotatef(Motion.at(p.rot, p.swing, p.spin, 0, wave, t), 1, 0, 0);
		GlStateManager.rotatef(Motion.at(p.rot, p.swing, p.spin, 1, wave, t), 0, 1, 0);
		GlStateManager.rotatef(Motion.at(p.rot, p.swing, p.spin, 2, wave, t), 0, 0, 1);
		if (p.list == 0) {
			p.list = compile(m, p);
		}
		if (p.glow) {
			glow(true);
		}
		if (p.alpha < 1) {
			GlStateManager.enableBlend();
			GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		}
		GlStateManager.callList(p.list); // not GL11: the FPS engine applies its matrices here
		if (p.alpha < 1) {
			GlStateManager.disableBlend();
		}
		if (p.glow) {
			glow(false);
		}
		if (p.parts != null) {
			for (Item.Part child : p.parts) {
				part(m, child, t, power);
			}
		}
		GlStateManager.popMatrix();
	}

	private static void glow(boolean on) {
		GlStateManager.activeTexture(GLX.GL_TEXTURE1);
		if (on) {
			GlStateManager.disableLighting();
			GlStateManager.disableTexture();
		} else {
			GlStateManager.enableLighting();
			GlStateManager.enableTexture();
		}
		GlStateManager.activeTexture(GLX.GL_TEXTURE0);
	}

	private static int compile(Item.Model m, Item.Part p) {
		int list = GL11.glGenLists(1);
		GL11.glNewList(list, GL11.GL_COMPILE);
		GL11.glBegin(GL11.GL_QUADS);
		for (float[] b : p.boxes) {
			int c = Integer.parseInt(m.colors[(int) b[6]].substring(1), 16);
			float x0 = b[0], y0 = b[1], z0 = b[2], x1 = x0 + b[3], y1 = y0 + b[4], z1 = z0 + b[5];
			// Glowing parts get no light, so the shading is part of the color.
			face(c, p, 0, 1, 0, 1, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
			face(c, p, 0, -1, 0, 0.72F, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
			face(c, p, 0, 0, 1, 0.92F, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
			face(c, p, 0, 0, -1, 0.92F, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
			face(c, p, 1, 0, 0, 0.84F, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
			face(c, p, -1, 0, 0, 0.84F, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
		}
		GL11.glEnd();
		GL11.glEndList();
		return list;
	}

	private static void face(int c, Item.Part p, float nx, float ny, float nz, float shade, float... v) {
		float k = (p.glow ? shade : 1) / 255;
		GL11.glColor4f((c >> 16 & 255) * k, (c >> 8 & 255) * k, (c & 255) * k, p.alpha);
		GL11.glNormal3f(nx, ny, nz);
		for (int i = 0; i < 12; i += 3) {
			GL11.glVertex3f(v[i], v[i + 1], v[i + 2]);
		}
	}

	// ---- capes -----------------------------------------------------------------

	private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Soul cape loader");
		t.setDaemon(true);
		return t;
	});
	private static final Map<String, Future<BufferedImage>> LOADING = new HashMap<>();
	private static final Map<String, Integer> CAPES = new HashMap<>();

	/** 0 while it loads. */
	public static int capeTexture(Item cape) {
		return texture(cape.id, cape.official() ? cape.file : cape.tex);
	}

	/** Small film of a moving cape for its card: the frames below each other. 0 for still ones and while it loads. */
	public static int film(Item cape) {
		return cape.frames < 2 ? 0 : texture(cape.id + " film", "capes/small/" + cape.id.substring(5) + ".jpg");
	}

	private static BufferedImage read(String file) throws IOException {
		File own = new File(file);
		if (!own.isAbsolute()) {
			return ImageIO.read(Wear.class.getResourceAsStream("/assets/soulclient/cosmetics/" + file));
		}
		// Official ones have room for an elytra beside the cape; ours are only the cape.
		BufferedImage all = ImageIO.read(own);
		return all.getSubimage(0, 0, all.getWidth() * 22 / 64, all.getHeight() * 17 / 32);
	}

	/** 0 while the picture is still being read. */
	private static int texture(String key, String file) {
		Integer id = CAPES.get(key);
		if (id != null) {
			return id;
		}
		Future<BufferedImage> f = LOADING.computeIfAbsent(key, k -> LOADER.submit(() -> read(file)));
		if (!f.isDone()) {
			return 0;
		}
		id = 0;
		try {
			id = TextureUtil.upload(TextureUtil.genTextures(), f.get(), !new File(file).isAbsolute(), true); // official ones stay crisp
			if (GLContext.getCapabilities().OpenGL30) {
				// Far away capes flicker without smaller copies.
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 3);
				GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LOD, 3); // Minecraft sets 0
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
				GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
			}
		} catch (Exception e) {
			SoulPvp.LOG.warn("Couldn't load {}", file, e);
		}
		LOADING.remove(key);
		CAPES.put(key, id);
		return id;
	}

	/** Our cape in place of Minecraft's, moving the same way. False when there is none to draw. */
	public static boolean cape(PlayerRenderer parent, ClientPlayerEntity e, float tickDelta) {
		Look look = look(e);
		if (look.wings()) {
			return true; // wings instead of any cape
		}
		Item cape = look.cape;
		if (cape != null && cape.official() && Look.preview == null && !e.isModelPartVisible(PlayerModelPart.CAPE)) {
			return false; // turned off in Minecraft's own options
		}
		int tex = cape == null ? 0 : capeTexture(cape);
		if (tex == 0) {
			return false;
		}
		GlStateManager.color4f(1, 1, 1, 1);
		GlStateManager.bindTexture(tex);
		GlStateManager.pushMatrix();
		GlStateManager.translatef(0, 0, e.getArmor(2) != null ? 0.19F : 0.125F);
		float lift = 0;
		float back;
		float side;
		if (Look.preview != null) {
			// Home screen and Locker: it hangs down in a light breeze, whatever the player does.
			double t = Motion.seconds();
			back = 5 + 4 * (float) Math.sin(t * 1.6);
			side = 3 * (float) Math.sin(t * 1.1);
		} else {
			double dx = e.lastCapeX + (e.capeX - e.lastCapeX) * tickDelta - (e.lastX + (e.x - e.lastX) * tickDelta);
			double dy = e.lastCapeY + (e.capeY - e.lastCapeY) * tickDelta - (e.lastY + (e.y - e.lastY) * tickDelta);
			double dz = e.lastCapeZ + (e.capeZ - e.lastCapeZ) * tickDelta - (e.lastZ + (e.z - e.lastZ) * tickDelta);
			float yaw = (e.lastBodyYaw + (e.bodyYaw - e.lastBodyYaw) * tickDelta) * (float) Math.PI / 180;
			double s = MathHelper.sin(yaw);
			double c = -MathHelper.cos(yaw);
			lift = MathHelper.clamp((float) dy * 10, -6, 32);
			back = Math.min(150, Math.max(0, (float) (dx * s + dz * c) * 100));
			side = MathHelper.clamp((float) (dx * c - dz * s) * 100, -40, 40);
			float bob = e.lastBob + (e.bob - e.lastBob) * tickDelta;
			lift += MathHelper.sin((e.lastWalkDistance + (e.walkDistance - e.lastWalkDistance) * tickDelta) * 6) * 32 * bob;
		}
		if (e.isSneaking()) {
			lift += 25;
		}
		GlStateManager.rotatef(6 + back / 2 + lift, 1, 0, 0);
		GlStateManager.rotatef(side / 2, 0, 0, 1);
		GlStateManager.rotatef(-side / 2, 0, 1, 0);
		GlStateManager.rotatef(180, 0, 1, 0);
		cloth(Motion.frame(cape), cape.frames);
		GlStateManager.popMatrix();
		return true;
	}

	/**
	 * Minecraft's cape box, drawn directly: the FPS engine batches model parts and
	 * would put the player's skin on it, as it doesn't know our textures.
	 */
	private static void cloth(int frame, int frames) {
		BufferBuilder b = Tesselator.getInstance().getBuffer();
		b.begin(GL11.GL_QUADS, DefaultVertexFormat.ENTITY);
		// x, y, z, then the place in the 22x17 picture
		side(b, frame, frames, 0, 0, -1, 5, 0, -1, 11, 1, -5, 0, -1, 1, 1, -5, 16, -1, 1, 17, 5, 16, -1, 11, 17);
		side(b, frame, frames, 0, 0, 1, -5, 0, 0, 22, 1, 5, 0, 0, 12, 1, 5, 16, 0, 12, 17, -5, 16, 0, 22, 17);
		side(b, frame, frames, -1, 0, 0, -5, 0, -1, 1, 1, -5, 0, 0, 0, 1, -5, 16, 0, 0, 17, -5, 16, -1, 1, 17);
		side(b, frame, frames, 1, 0, 0, 5, 0, 0, 12, 1, 5, 0, -1, 11, 1, 5, 16, -1, 11, 17, 5, 16, 0, 12, 17);
		side(b, frame, frames, 0, -1, 0, 5, 0, 0, 11, 0, -5, 0, 0, 1, 0, -5, 0, -1, 1, 1, 5, 0, -1, 11, 1);
		side(b, frame, frames, 0, 1, 0, 5, 16, -1, 21, 1, -5, 16, -1, 11, 1, -5, 16, 0, 11, 0, 5, 16, 0, 21, 0);
		Tesselator.getInstance().end();
	}

	private static void side(BufferBuilder b, int frame, int frames, int nx, int ny, int nz, float... v) {
		for (int i = 0; i < 20; i += 5) {
			b.vertex(v[i] * PX, v[i + 1] * PX, v[i + 2] * PX).texture(v[i + 3] / 22, (frame + v[i + 4] / 17) / frames).normal(nx, ny, nz).nextVertex();
		}
	}

	// ---- auras and badges --------------------------------------------------------

	private static final Map<String, Integer> SHEETS = new HashMap<>();

	private static int sheet(String name) {
		return SHEETS.computeIfAbsent(name, n -> {
			try {
				return TextureUtil.upload(TextureUtil.genTextures(), ImageIO.read(Wear.class.getResourceAsStream("/assets/soulclient/cosmetics/" + n + ".png")), false, true);
			} catch (Exception e) {
				SoulPvp.LOG.warn("Couldn't load {}", n, e);
				return 0;
			}
		});
	}

	/** x, y, z: feet of the player relative to the camera. */
	public static void aura(ClientPlayerEntity e, double x, double y, double z, float camYaw, float camPitch) {
		Item item = look(e).aura;
		if (item == null || Cfg.AURAS.index() == 2 || Cfg.AURAS.index() == 1 && e != Minecraft.getInstance().player || e.isSpectator()) {
			return;
		}
		Item.Aura a = item.aura;
		double t = Motion.seconds() + (e.getUuid().hashCode() & 63);
		double cy = Math.toRadians(camYaw);
		double cp = Math.toRadians(camPitch);
		// Camera right and up, so every particle faces the viewer.
		float rx = (float) Math.cos(cy), rz = (float) Math.sin(cy);
		float ux = (float) (Math.sin(cy) * Math.sin(cp)), uy = (float) Math.cos(cp), uz = (float) (-Math.cos(cy) * Math.sin(cp));

		GlStateManager.pushMatrix();
		GlStateManager.translatef((float) x, (float) y, (float) z);
		GlStateManager.disableLighting();
		GlStateManager.disableCull();
		GlStateManager.activeTexture(GLX.GL_TEXTURE1);
		GlStateManager.disableTexture();
		GlStateManager.activeTexture(GLX.GL_TEXTURE0);
		GlStateManager.enableBlend();
		GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GlStateManager.depthMask(false);
		GlStateManager.bindTexture(sheet("sprites"));
		float cell = 1F / Motion.SPRITES;
		float u0 = a.sprite * cell;
		float[] p = new float[4];
		BufferBuilder b = Tesselator.getInstance().getBuffer();
		b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < a.n; i++) {
			Motion.place(a, i, t, p);
			if (p[3] <= 0.03F) {
				continue;
			}
			int c = Integer.parseInt(a.colors[i % a.colors.length].substring(1), 16);
			int al = (int) (p[3] * 255);
			for (int k = 0; k < 4; k++) {
				float sx = (k == 0 || k == 3 ? -1 : 1) * a.size;
				float sy = (k < 2 ? -1 : 1) * a.size;
				b.vertex(p[0] + rx * sx + ux * sy, p[1] + uy * sy, p[2] + rz * sx + uz * sy)
						.texture(sx < 0 ? u0 : u0 + cell, k < 2 ? 1 : 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, al).nextVertex();
			}
		}
		Tesselator.getInstance().end();
		GlStateManager.depthMask(true);
		GlStateManager.disableBlend();
		GlStateManager.activeTexture(GLX.GL_TEXTURE1);
		GlStateManager.enableTexture();
		GlStateManager.activeTexture(GLX.GL_TEXTURE0);
		GlStateManager.enableLighting();
		GlStateManager.enableCull();
		GlStateManager.color4f(1, 1, 1, 1);
		GlStateManager.popMatrix();
	}

	/** The badge texture region is drawn by the caller's quad: used by name tags and the Locker. */
	public static int badgeSheet() {
		return sheet("badges");
	}

	/** Left of the name, in the name tag's own coordinates. */
	public static void badge(Item badge, float textLeft) {
		GlStateManager.enableBlend();
		GlStateManager.disableLighting();
		GlStateManager.bindTexture(badgeSheet());
		float x = textLeft - 11;
		float u0 = Motion.badgeU(badge, 0);
		float u1 = Motion.badgeU(badge, 1);
		BufferBuilder b = Tesselator.getInstance().getBuffer();
		b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
		b.vertex(x, 8, 0).texture(u0, 1).nextVertex();
		b.vertex(x + 8, 8, 0).texture(u1, 1).nextVertex();
		b.vertex(x + 8, 0, 0).texture(u1, 0).nextVertex();
		b.vertex(x, 0, 0).texture(u0, 0).nextVertex();
		Tesselator.getInstance().end();
	}
}
