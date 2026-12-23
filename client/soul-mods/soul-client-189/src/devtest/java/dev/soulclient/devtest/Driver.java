package dev.soulclient.devtest;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Presets;
import dev.soulclient.pvp.ui.HudEditScreen;
import dev.soulclient.pvp.ui.QuickPlayScreen;
import dev.soulclient.pvp.ui.SoulMenuScreen;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.world.WorldSettings;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.Callable;

/** Plays the script named by -Dsoul.script, one command per line, so builds can be checked unattended. */
public final class Driver implements ClientModInitializer {
	private static Minecraft mc;

	@Override
	public void onInitializeClient() {
		String script = System.getProperty("soul.script");
		if (script == null) {
			return;
		}
		Thread t = new Thread(() -> run(script), "Soul test driver");
		t.setDaemon(true);
		t.start();
	}

	private static <T> T main(Callable<T> c) throws Exception {
		return mc.executeTask(c).get();
	}

	private static void run(String script) {
		try {
			while (Minecraft.getInstance() == null || Minecraft.getInstance().screen == null) {
				Thread.sleep(200);
			}
			mc = Minecraft.getInstance();
			for (String line : Files.readAllLines(Paths.get(script))) {
				if (!line.trim().isEmpty() && !line.startsWith("#")) {
					step(line.trim().split(" ", 3));
				}
			}
		} catch (Throwable e) {
			System.out.println("[TEST] FAILED " + e);
			e.printStackTrace();
		}
		System.out.println("[TEST] done");
		mc.stop();
	}

	private static void step(String[] a) throws Exception {
		System.out.println("[TEST] " + String.join(" ", a));
		switch (a[0]) {
			case "wait":
				Thread.sleep(Long.parseLong(a[1]));
				break;
			case "shot":
				Thread.sleep(400);
				main(() -> Screenshot.take(mc.gameDir, a[1] + ".png", mc.width, mc.height, mc.getRenderTarget()));
				break;
			case "world":
				main(() -> {
					WorldSettings s = new WorldSettings(Long.parseLong(a[1]), WorldSettings.GameMode.CREATIVE, true, false, net.minecraft.world.gen.WorldGeneratorType.DEFAULT);
					s.enableCommands();
					mc.startGame("devtest" + a[1], "devtest", s);
					return null;
				});
				while (mc.world == null || mc.player == null) {
					Thread.sleep(200);
				}
				break;
			case "say":
				main(() -> {
					mc.player.sendChat(a.length > 2 ? a[1] + " " + a[2] : a[1]);
					return null;
				});
				break;
			case "screen":
				main(() -> {
					mc.openScreen(a[1].equals("none") ? null : a[1].equals("pause") ? new GameMenuScreen() : a[1].equals("hud") ? new HudEditScreen(null)
							: a[1].equals("quick") ? new QuickPlayScreen(null) : new SoulMenuScreen(null));
					if (a[1].equals("menu")) {
						((SoulMenuScreen) mc.screen).show(Integer.parseInt(a[2]));
					}
					return null;
				});
				break;
			case "cfg":
				main(() -> {
					for (Cfg.Opt o : Cfg.ALL) {
						if (o.id.equals(a[1])) {
							o.set(Double.parseDouble(a[2]));
						}
					}
					return null;
				});
				break;
			case "uncap":
				main(() -> {
					java.lang.reflect.Field f = Cfg.Opt.class.getDeclaredField("value");
					f.setAccessible(true);
					f.set(Cfg.BACKGROUND_FPS, 10000d);
					mc.options.pauseOnUnfocus = false;
					return null;
				});
				break;
			case "hover":
				main(() -> {
					mc.player.abilities.flying = true;
					mc.player.syncAbilities();
					return null;
				});
				break;
			case "tp":
				main(() -> {
					mc.player.sendChat("/tp " + a[1].replace(',', ' ') + " " + a[2].replace(',', ' '));
					return null;
				});
				break;
			case "preset":
				main(() -> {
					Presets.valueOf(a[1]).apply();
					return null;
				});
				break;
			case "key":
				main(() -> {
					for (KeyBinding k : mc.options.keyBindings) {
						if (k.getName().replace(" ", "").equals(a[1])) {
							KeyBinding.set(k.getKeyCode(), a[2].equals("1"));
							if (a[2].equals("1")) {
								KeyBinding.click(k.getKeyCode());
							}
						}
					}
					return null;
				});
				break;
			case "view":
				main(() -> mc.options.perspective = Integer.parseInt(a[1]));
				break;
			case "look":
				main(() -> {
					mc.player.yaw = Float.parseFloat(a[1]);
					mc.player.pitch = Float.parseFloat(a[2]);
					return null;
				});
				break;
			case "fps": {
				int n = Integer.parseInt(a[2]);
				double sum = 0;
				int min = Integer.MAX_VALUE;
				for (int i = 0; i < n; i++) {
					Thread.sleep(1000);
					int f = Minecraft.getCurrentFps();
					sum += f;
					min = Math.min(min, f);
				}
				System.out.printf("[TEST] FPS %s avg=%.0f min=%d%n", a[1], sum / n, min);
				break;
			}
			default:
				throw new IllegalArgumentException(a[0]);
		}
	}
}
