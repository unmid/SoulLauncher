package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.soul.Look;
import dev.soulclient.pvp.soul.Wear;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
abstract class PlayerRendererMixin extends LivingEntityRenderer<ClientPlayerEntity> {
	private PlayerRendererMixin(EntityRenderDispatcher d, Model m, float f) {
		super(d, m, f);
	}

	@Inject(method = "<init>(Lnet/minecraft/client/render/entity/EntityRenderDispatcher;Z)V", at = @At("TAIL"))
	private void soul$wear(EntityRenderDispatcher d, boolean thinArms, CallbackInfo ci) {
		addLayer(new Wear((PlayerRenderer) (Object) this));
	}

	/** The Locker shows capes and wings from behind, which the inventory view can't. */
	@Inject(method = "applyRotation(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;FFF)V", at = @At("HEAD"))
	private void soul$turn(ClientPlayerEntity e, float bob, float bodyYaw, float tickDelta, CallbackInfo ci) {
		if (Look.preview != null) {
			GlStateManager.rotatef(Look.turn, 0, 1, 0);
		}
	}

	@Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDFF)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V", shift = At.Shift.AFTER))
	private void soul$aura(ClientPlayerEntity e, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
		Wear.aura(e, x, y, z, dispatcher.cameraYaw, dispatcher.cameraPitch);
	}
}
