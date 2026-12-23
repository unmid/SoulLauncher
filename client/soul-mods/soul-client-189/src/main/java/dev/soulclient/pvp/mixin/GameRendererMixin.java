package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.Zoom;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.render.GameRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void soul$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
		if (world) {
			float z = Zoom.factor();
			if (z != 1) {
				cir.setReturnValue(cir.getReturnValueF() / z);
			}
		}
	}

	@Redirect(method = "render(FJ)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/options/GameOptions;mouseSensitivity:F", opcode = Opcodes.GETFIELD))
	private float soul$sensitivity(GameOptions o) {
		return Zoom.sensitivity(o.mouseSensitivity);
	}

	@Redirect(method = "updateLightMap", at = @At(value = "FIELD", target = "Lnet/minecraft/client/options/GameOptions;gamma:F", opcode = Opcodes.GETFIELD))
	private float soul$fullbright(GameOptions o) {
		return Cfg.FULLBRIGHT.on() ? 1000 : o.gamma;
	}
}
