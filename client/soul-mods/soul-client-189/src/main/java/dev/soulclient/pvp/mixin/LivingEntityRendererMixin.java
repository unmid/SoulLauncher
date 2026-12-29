package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.soul.Doll;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	@Inject(method = "shouldRenderNameTag(Lnet/minecraft/entity/living/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void soul$ownTag(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
		if (e instanceof Doll) {
			cir.setReturnValue(false);
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (e == mc.player && Cfg.OWN_NAMETAG.on() && mc.options.perspective != 0 && mc.screen == null && !mc.options.hideGui && !e.isInvisible()) {
			cir.setReturnValue(true);
		}
	}

	/** Red, green, blue and strength for each choice of Hit Color. */
	private static final float[][] SOUL$HIT = {{1, 0, 0, 0.3F}, {1, 0.68F, 0.1F, 0.42F}, {0.15F, 0.5F, 1, 0.4F}, {0.2F, 1, 0.35F, 0.35F}, {1, 1, 1, 0.45F}, {0, 0, 0, 0}};

	@ModifyArg(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 0))
	private float soul$hitRed(float v) {
		return SOUL$HIT[Cfg.HIT_COLOR.index()][0];
	}

	@ModifyArg(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 1))
	private float soul$hitGreen(float v) {
		return SOUL$HIT[Cfg.HIT_COLOR.index()][1];
	}

	@ModifyArg(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 2))
	private float soul$hitBlue(float v) {
		return SOUL$HIT[Cfg.HIT_COLOR.index()][2];
	}

	@ModifyArg(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 3))
	private float soul$hitStrength(float v) {
		return SOUL$HIT[Cfg.HIT_COLOR.index()][3];
	}
}
