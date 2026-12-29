package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.soul.Wear;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.CapeLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CapeLayer.class)
abstract class CapeLayerMixin {
	@Shadow
	@Final
	private PlayerRenderer parent;

	@Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;FFFFFFF)V", at = @At("HEAD"), cancellable = true)
	private void soul$cape(ClientPlayerEntity e, float walk, float walkSpeed, float tickDelta, float bob, float yaw, float pitch, float scale, CallbackInfo ci) {
		if (Wear.cape(parent, e, tickDelta)) {
			ci.cancel();
		}
	}
}
