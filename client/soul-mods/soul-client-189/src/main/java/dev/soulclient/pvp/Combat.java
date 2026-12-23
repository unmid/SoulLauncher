package dev.soulclient.pvp;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;

/** Watches your own hits for the combo and reach read-outs. Display only. */
public final class Combat {
	private Combat() {
	}

	private static LivingEntity target;
	private static int targetHurt;
	private static int ownHurt;
	private static int combo;
	private static int sinceHit;
	private static double reach;

	public static void onAttack(Entity e) {
		Minecraft mc = Minecraft.getInstance();
		HitResult hit = mc.crosshairTarget;
		if (hit != null && hit.entity == e && hit.facePos != null) {
			Vec3d eye = mc.player.getEyePosition(1);
			reach = eye.distanceTo(hit.facePos);
			sinceHit = 0;
		}
		if (e instanceof LivingEntity && e != target) {
			target = (LivingEntity) e;
			targetHurt = target.damagedTimer;
			combo = 0;
		}
	}

	static void tick(Minecraft mc) {
		if (++sinceHit > 60) {
			reach = 0;
			combo = 0;
			target = null;
		}
		if (target != null) {
			// The hurt timer jumping up is the server confirming the hit.
			if (target.damagedTimer > targetHurt) {
				combo++;
				sinceHit = 0;
			}
			targetHurt = target.damagedTimer;
		}
		if (mc.player.damagedTimer > ownHurt) {
			combo = 0;
		}
		ownHurt = mc.player.damagedTimer;
	}

	public static int combo() {
		return combo;
	}

	public static double lastReach() {
		return reach;
	}
}
