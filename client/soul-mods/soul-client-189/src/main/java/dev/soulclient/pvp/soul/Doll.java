package dev.soulclient.pvp.soul;

import com.mojang.authlib.GameProfile;
import dev.soulclient.pvp.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.resource.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.gen.WorldGeneratorType;

/** Our own player where there is no world: the home screen and the Locker opened from it. */
public final class Doll extends RemoteClientPlayerEntity {
	private static World nowhere;
	private static Doll me;

	private Doll(GameProfile profile) {
		super(nowhere, profile);
		getSyncedData().update(10, (byte) 127); // second skin layer
	}

	public static Doll get() {
		Minecraft mc = Minecraft.getInstance();
		if (nowhere == null) {
			// An empty world on no server: an entity can't be made without one.
			nowhere = new ClientWorld(null,
					new WorldSettings(0, WorldSettings.GameMode.SURVIVAL, false, false, WorldGeneratorType.FLAT), 0, Difficulty.PEACEFUL, mc.profiler);
		}
		if (me == null || !me.getName().equals(Mc.name())) {
			me = new Doll(new GameProfile(null, Mc.name()));
		}
		me.ticks = (int) (System.currentTimeMillis() / 50 % 1_000_000); // breathing
		return me;
	}

	@Override
	public boolean isSpectator() {
		return false;
	}

	@Override
	public boolean hasInfo() {
		return true;
	}

	@Override
	public boolean hasSkinTexture() {
		return true;
	}

	@Override
	public Identifier getSkinTextureLocation() {
		return Mc.skin();
	}

	@Override
	public Identifier getCapeTextureLocation() {
		return null;
	}

	@Override
	public String getModelType() {
		return Mc.slim() ? "slim" : "default";
	}
}
