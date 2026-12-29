package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.hypixel.Hypixel;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalClientPlayerEntity.class)
abstract class LocalClientPlayerEntityMixin {
	@Inject(method = "sendChat", at = @At("HEAD"))
	private void soul$said(String message, CallbackInfo ci) {
		Hypixel.said(message);
	}
}
