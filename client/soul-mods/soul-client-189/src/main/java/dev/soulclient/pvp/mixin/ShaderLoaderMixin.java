package dev.soulclient.pvp.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Indexing a constant vector with a computed number crashes the shader linker of
 * old Intel drivers (seen on HD 2500, 10.18.10.4252), taking the whole game down
 * when a world loads. Plain comparisons give the same value on every driver.
 */
@Pseudo
@Mixin(targets = "org.embeddedt.embeddium.impl.render.shader.ShaderLoader", remap = false)
abstract class ShaderLoaderMixin {
	private static final String CRASHES = "return ALPHA_CUTOFF[(material >> MATERIAL_ALPHA_CUTOFF_OFFSET) & 3u];";
	private static final String WORKS = "uint i = (material >> MATERIAL_ALPHA_CUTOFF_OFFSET) & 3u; return i == 0u ? 0.0 : i == 1u ? 0.01 : i == 2u ? 0.1 : 0.5;";

	@Inject(method = "downgradeIfNeeded", at = @At("RETURN"), cancellable = true)
	private static void soul$fix(CallbackInfoReturnable<String> cir) {
		if (cir.getReturnValue().contains(CRASHES)) {
			cir.setReturnValue(cir.getReturnValue().replace(CRASHES, WORKS));
		}
	}
}
