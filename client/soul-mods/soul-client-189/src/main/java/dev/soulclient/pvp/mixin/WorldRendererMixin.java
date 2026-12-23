package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.hud.Overlay;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.world.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
abstract class WorldRendererMixin {
	@Shadow
	private ClientWorld world;

	@Inject(method = "renderBlockOutline", at = @At("HEAD"), cancellable = true)
	private void soul$outline(PlayerEntity camera, HitResult hit, int mode, float tickDelta, CallbackInfo ci) {
		if (Cfg.BLOCK_OUTLINE.index() != 0) {
			if (mode == 0) {
				Overlay.blockOutline(world, camera, hit, tickDelta);
			}
			ci.cancel();
		}
	}
}
