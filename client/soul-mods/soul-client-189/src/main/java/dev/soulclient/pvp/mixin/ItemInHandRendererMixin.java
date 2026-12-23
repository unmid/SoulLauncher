package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
	/** 1.8 passes 0 here while an item is in use, which is what removed block-hitting. */
	@ModifyArg(method = "renderInFirstPerson", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;applyFirstPersonTransform(FF)V"))
	private float soul$blockHit(float swing, float tickDelta) {
		LocalClientPlayerEntity p = Minecraft.getInstance().player;
		return Cfg.OLD_ANIMATIONS.on() && p.hasItemInUse() ? p.getAttackAnimationProgress(tickDelta) : swing;
	}

	@ModifyArg(method = "renderOnFireEffect", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V"))
	private float soul$lowFire(float y) {
		return Cfg.LOW_FIRE.on() ? y - 0.25f : y;
	}
}
