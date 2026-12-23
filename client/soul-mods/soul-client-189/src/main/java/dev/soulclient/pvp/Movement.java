package dev.soulclient.pvp;

import dev.soulclient.pvp.mixin.KeyBindingAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.KeyBinding;

/** Toggle sprint and sneak. They hold down the real key, so the server sees perfectly normal input. */
public final class Movement {
	private Movement() {
	}

	private static final Toggle SPRINT = new Toggle(true);
	private static final Toggle SNEAK = new Toggle(false);
	private static double speed;

	private static final class Toggle {
		private final boolean startOn;
		private boolean on;
		private boolean wasEnabled;

		Toggle(boolean startOn) {
			this.startOn = startOn;
		}

		void tick(KeyBinding key, boolean enabled) {
			if (enabled) {
				if (!wasEnabled) {
					on = startOn;
				}
				while (key.consumeClick()) {
					on = !on;
				}
				((KeyBindingAccessor) key).soul$setPressed(on);
			} else if (wasEnabled) {
				on = false;
				((KeyBindingAccessor) key).soul$setPressed(GameOptions.isPressed(key));
			}
			wasEnabled = enabled;
		}
	}

	static void tick(Minecraft mc) {
		LocalClientPlayerEntity p = mc.player;
		double dx = p.x - p.lastX;
		double dz = p.z - p.lastZ;
		speed = Math.sqrt(dx * dx + dz * dz) * 20;
		if (mc.screen == null) {
			SPRINT.tick(mc.options.sprintKey, Cfg.TOGGLE_SPRINT.on());
			SNEAK.tick(mc.options.sneakKey, Cfg.TOGGLE_SNEAK.on());
		}
	}

	public static double speed() {
		return speed;
	}

	/** Text for the HUD, or null when nothing is toggled. */
	public static String status() {
		LocalClientPlayerEntity p = Minecraft.getInstance().player;
		if (p.abilities.flying) {
			return "Flying";
		}
		if (SNEAK.on) {
			return "Sneaking (toggled)";
		}
		return SPRINT.on ? "Sprinting (toggled)" : p.isSprinting() ? "Sprinting" : null;
	}
}
