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
							: a[1].equals("title") ? new dev.soulclient.pvp.ui.SoulTitleScreen() : a[1].equals("quick") ? new QuickPlayScreen(null) : new SoulMenuScreen(null));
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
			case "wear": // wear cape_soul,hat_cap ("-" takes everything off)
				for (String slot : dev.soulclient.pvp.soul.Item.SLOTS) {
					dev.soulclient.pvp.soul.Link.act("equip", "slot", slot);
				}
				if (!a[1].equals("-")) {
					for (String id : a[1].split(",")) {
						dev.soulclient.pvp.soul.Link.act("equip", "slot", id.substring(0, id.indexOf('_')), "id", id);
					}
				}
				Thread.sleep(700);
				break;
			case "scroll":
				main(() -> {
					java.lang.reflect.Field f = SoulMenuScreen.class.getDeclaredField("scrollTo");
					f.setAccessible(true);
					f.set(mc.screen, Float.parseFloat(a[1]));
					return null;
				});
				break;
			case "slot":
				main(() -> {
					java.lang.reflect.Field f = SoulMenuScreen.class.getDeclaredField("slot");
					f.setAccessible(true);
					f.set(null, Integer.parseInt(a[1]));
					((SoulMenuScreen) mc.screen).show(6);
					return null;
				});
				break;
			case "dummy": // dummy <uuid> dx,dz,yaw : another player next to us
				main(() -> {
					String[] at = a[2].split(",");
					net.minecraft.client.entity.living.player.RemoteClientPlayerEntity p = new net.minecraft.client.entity.living.player.RemoteClientPlayerEntity(mc.world,
							new com.mojang.authlib.GameProfile(java.util.UUID.fromString(a[1]), "Dummy" + at[0].replace("-", "m")));
					float yaw = Float.parseFloat(at[2]);
					p.updatePositionAndAngles(mc.player.x + Double.parseDouble(at[0]), mc.player.y, mc.player.z + Double.parseDouble(at[1]), yaw, 0f);
					p.headYaw = p.lastHeadYaw = p.bodyYaw = p.lastBodyYaw = yaw;
					p.capeX = p.lastCapeX = p.x;
					p.capeY = p.lastCapeY = p.y;
					p.capeZ = p.lastCapeZ = p.z;
					mc.world.addEntity(p);
					return null;
				});
				break;
			case "click": // click x,y in parts of the window (0..1)
				main(() -> {
					String[] at = a[1].split(",");
					org.lwjgl.input.Mouse.setCursorPosition(Math.round(Float.parseFloat(at[0]) * mc.width), Math.round((1 - Float.parseFloat(at[1])) * mc.height));
					return null;
				});
				Thread.sleep(300);
				main(() -> {
					((dev.soulclient.pvp.ui.SoulScreen) mc.screen).press();
					return null;
				});
				break;
			case "chat": // a line from the server
				main(() -> {
					String line = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)).replace("&", "\u00a7");
					mc.getNetworkHandler().handleChatMessage(new net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket(new net.minecraft.text.LiteralText(line)));
					return null;
				});
				break;
			case "hypixel": // a chat line as if from Hypixel
				main(() -> {
					dev.soulclient.pvp.soul.Invites.hypixel(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)));
					return null;
				});
				break;
			case "kicked":
				main(() -> {
					dev.soulclient.pvp.SoulPvp.lastServer = new net.minecraft.client.options.ServerListEntry("x", "play.example.net", false);
					mc.openScreen(new net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen(null, "connect.failed", new net.minecraft.text.LiteralText("Timed out")));
					return null;
				});
				break;
			case "parse": { // checks against lines Hypixel really sends
				Class<?> g = dev.soulclient.pvp.hypixel.Game.class;
				java.lang.reflect.Method read = g.getDeclaredMethod("read", String.class, java.util.List.class);
				read.setAccessible(true);
				for (String[] t : new String[][]{
						{"BED WARS", "12/28/26  m12AB", "", "Map: Lotus", "Players: 7/8", "", "Starting in 14s", "Mode: Solo", "www.hypixel.net"},
						{"BED WARS", "12/28/26  m12AB", "Diamond II in 4:32", "R Red: V YOU", "B Blue: 3", "Kills: 4", "Final Kills: 2", "Beds Broken: 1", "www.hypixel.net"},
						{"SKYWARS", "12/28/26  m31C", "Next Event:", "Refill 2:11", "Players left: 7", "Kills: 3", "Map: Frostbite", "Mode: Insane", "www.hypixel.net"}}) {
					read.invoke(null, t[0], java.util.Arrays.asList(t).subList(1, t.length));
					System.out.println("[TEST] parsed " + dev.soulclient.pvp.hypixel.Game.name() + " | " + dev.soulclient.pvp.hypixel.Game.map() + " | " + dev.soulclient.pvp.hypixel.Game.lines() + " | started " + (dev.soulclient.pvp.hypixel.Game.startedAt() > 0));
				}
				break;
			}
			case "title":
				main(() -> {
					mc.gui.setTitles(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)), null, 10, 60, 10);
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
