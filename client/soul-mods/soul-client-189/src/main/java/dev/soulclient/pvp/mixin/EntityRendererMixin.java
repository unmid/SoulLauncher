package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.soul.Item;
import dev.soulclient.pvp.soul.Wear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
	/** Right after the name was drawn, while the tag's matrix is still active. */
	@Inject(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/platform/GlStateManager;enableLighting()V"))
	private void soul$badge(Entity e, String name, double x, double y, double z, int distance, CallbackInfo ci) {
		// Servers draw a second line (hearts, ranks) through the same method.
		if (e instanceof ClientPlayerEntity && name.contains(e.getName())) {
			Item badge = Wear.look((ClientPlayerEntity) e).badge;
			if (badge != null) {
				Wear.badge(badge, -Minecraft.getInstance().textRenderer.getWidth(name) / 2f);
			}
		}
	}
}
