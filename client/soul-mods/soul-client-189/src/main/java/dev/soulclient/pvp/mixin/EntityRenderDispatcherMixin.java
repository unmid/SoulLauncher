package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void soul$distance(Entity e, Culler view, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
		Entity camera = Minecraft.getInstance().getCamera();
		// The dragon and wither are meant to be seen from afar; ridden and glowing-big things too.
		if (camera == null || e.width > 3) {
			return;
		}
		double max = (e instanceof PlayerEntity ? Cfg.PLAYER_DISTANCE : e instanceof ArmorStandEntity ? Cfg.STAND_DISTANCE : Cfg.ENTITY_DISTANCE).get();
		if (e.squaredDistanceTo(camera) > max * max) {
			cir.setReturnValue(false);
		}
	}
}
