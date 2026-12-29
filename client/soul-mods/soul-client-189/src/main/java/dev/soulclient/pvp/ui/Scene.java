package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.SoulPvp;
import org.jcodec.codecs.mpeg12.MPEGDecoder;
import org.jcodec.codecs.mpeg12.MPEGES;
import org.jcodec.common.io.ByteBufferSeekableByteChannel;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Packet;
import org.jcodec.common.model.Picture;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Moving picture behind the home screen: a silent 60 fps clip, another one
 * each time the game starts. Unpacked in the background a few frames ahead;
 * everything stops a second after it was last shown.
 */
final class Scene {
	private Scene() {
	}

	private static final String[] CLIPS = {"rain", "camp", "sakura", "cafe"};
	private static final String CLIP = CLIPS[new Random().nextInt(CLIPS.length)];
	private static final int W = 1024;
	private static final int H = 576;
	private static final long FRAME_NS = 1_000_000_000L / 60;
	private static final int AHEAD = 3;

	private static final BlockingQueue<int[]> READY = new ArrayBlockingQueue<>(AHEAD);
	private static final BlockingQueue<int[]> FREE = new ArrayBlockingQueue<>(AHEAD + 1);

	private static int texture;
	private static long due;
	private static long lastDraw;
	private static float fade;
	private static boolean any;
	private static Thread worker;
	private static volatile long wanted;
	private static volatile boolean broken;

	/** Draws the frame of this moment over whatever is there. */
	static void draw(float w, float h, float u0, float v0, float u1, float v1) {
		if (!Cfg.SCENES.on() || broken) {
			return;
		}
		long now = System.nanoTime();
		wanted = now;
		if (texture == 0) {
			texture = Gl.upload(new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB), true);
			for (int i = 0; i <= AHEAD; i++) {
				FREE.add(new int[W * H]);
			}
		}
		if (worker == null || !worker.isAlive()) {
			worker = new Thread(Scene::play, "Soul scene");
			worker.setDaemon(true);
			worker.setPriority(Thread.MIN_PRIORITY);
			worker.start();
		}
		if (now - lastDraw > 500_000_000L) {
			due = now;
		}
		float dt = Math.min(0.1f, (now - lastDraw) / 1e9f);
		lastDraw = now;
		// The newest frame whose time has come; a slow screen skips some. Half a
		// frame of slack, so a 60 Hz screen gets a new one every time.
		int[] frame = null;
		while (now - due >= -FRAME_NS / 2) {
			int[] next = READY.poll();
			if (next == null) {
				due = now; // decoding fell behind: go on from here
				break;
			}
			if (frame != null) {
				FREE.offer(frame);
			}
			frame = next;
			due += FRAME_NS;
		}
		if (frame != null) {
			Gl.update(texture, W, H, frame);
			FREE.offer(frame);
			any = true;
		}
		if (any) {
			fade = Math.min(1, fade + dt * 2);
			Draw.image(texture, 0, 0, w, h, u0, v0, u1, v1, Draw.alpha(0xFFFFFFFF, fade));
		}
	}

	private static void play() {
		try {
			byte[] file = read("/assets/soulclient/backgrounds/" + CLIP + ".m1v");
			// Room for whole blocks, whatever the decoder asks for.
			Picture room = Picture.create(W + 64, H + 64, ColorSpace.YUV444);
			while (used()) {
				MPEGDecoder decoder = new MPEGDecoder();
				MPEGES frames = new MPEGES(ByteBufferSeekableByteChannel.readFromByteBuffer(ByteBuffer.wrap(file)), 65536);
				// Pictures come in coding order. One that others build on is shown after those in between.
				int[] held = null;
				for (Packet p = frames.getFrame(); p != null && used(); p = frames.getFrame()) {
					ByteBuffer data = p.getData();
					int type = type(data);
					Picture pic = decoder.decodeFrame(data, room.getData());
					int[] px = null;
					while (px == null && used()) {
						px = FREE.poll(200, TimeUnit.MILLISECONDS);
					}
					if (px == null) {
						break;
					}
					rgb(pic, px);
					if (type == 3) {
						show(px);
					} else {
						show(held);
						held = px;
					}
				}
				show(held);
			}
		} catch (Exception e) {
			SoulPvp.LOG.warn("No moving home screen", e);
			broken = true;
		}
	}

	private static void show(int[] px) throws InterruptedException {
		if (px == null) {
			return;
		}
		while (!READY.offer(px, 200, TimeUnit.MILLISECONDS)) {
			if (!used()) {
				FREE.offer(px);
				return;
			}
		}
	}

	/** 1 whole picture, 2 built on an earlier one, 3 built on both neighbours. */
	private static int type(ByteBuffer b) {
		for (int i = b.position(); i + 5 < b.limit(); i++) {
			if (b.get(i) == 0 && b.get(i + 1) == 0 && b.get(i + 2) == 1 && b.get(i + 3) == 0) {
				return b.get(i + 5) >> 3 & 7;
			}
		}
		return 1;
	}

	private static void rgb(Picture pic, int[] out) {
		byte[] luma = pic.getPlaneData(0);
		byte[] blue = pic.getPlaneData(1);
		byte[] red = pic.getPlaneData(2);
		int stride = pic.getPlaneWidth(0);
		int half = pic.getPlaneWidth(1);
		for (int y = 0; y < H; y++) {
			int at = y * stride;
			int c = (y >> 1) * half;
			int o = y * W;
			for (int x = 0; x < W; x += 2, c++) {
				int u = blue[c];
				int v = red[c];
				int r = 409 * v + 128;
				int g = -100 * u - 208 * v + 128;
				int b = 516 * u + 128;
				// Samples are stored minus 128; black is 16.
				int l = 298 * (luma[at + x] + 112);
				out[o + x] = 0xFF000000 | clamp(l + r) << 16 | clamp(l + g) << 8 | clamp(l + b);
				l = 298 * (luma[at + x + 1] + 112);
				out[o + x + 1] = 0xFF000000 | clamp(l + r) << 16 | clamp(l + g) << 8 | clamp(l + b);
			}
		}
	}

	private static int clamp(int v) {
		return v < 0 ? 0 : v > 65535 ? 255 : v >> 8;
	}

	private static boolean used() {
		return System.nanoTime() - wanted < 1_000_000_000L;
	}

	private static byte[] read(String path) throws Exception {
		try (InputStream in = Scene.class.getResourceAsStream(path)) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] part = new byte[65536];
			for (int n = in.read(part); n >= 0; n = in.read(part)) {
				out.write(part, 0, n);
			}
			return out.toByteArray();
		}
	}
}
