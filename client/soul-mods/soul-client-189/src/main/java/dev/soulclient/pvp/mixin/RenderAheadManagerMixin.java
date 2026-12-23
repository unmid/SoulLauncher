package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.SoulPvp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Argentum waits for the graphics card without a time limit. Old Intel drivers
 * (HD 2500/4000) can lose that signal, which froze the game for good on the
 * home screen. Give up after a moment, and stop using the feature if it keeps failing.
 */
@Pseudo
@Mixin(targets = "org.embeddedt.embeddium.impl.render.frame.RenderAheadManager", remap = false)
abstract class RenderAheadManagerMixin {
	@Unique
	private static final long LIMIT_NS = 100_000_000L;
	@Unique
	private long soul$started;
	@Unique
	private int soul$lost;

	@ModifyArg(method = "startFrame", index = 2, at = @At(value = "INVOKE", target = "Lorg/taumc/celeritas/lwjgl/LWJGLService;glClientWaitSync(JIJ)I"))
	private long soul$limit(long forever) {
		soul$started = System.nanoTime();
		return LIMIT_NS;
	}

	@Inject(method = "startFrame", at = @At("RETURN"))
	private void soul$judge(int limit, CallbackInfo ci) {
		if (soul$started != 0 && System.nanoTime() - soul$started >= LIMIT_NS && ++soul$lost == 3) {
			SoulPvp.LOG.warn("The graphics driver doesn't answer frame syncs; running without them");
		}
		soul$started = 0;
	}

	@Inject(method = {"startFrame", "endFrame"}, at = @At("HEAD"), cancellable = true)
	private void soul$skip(CallbackInfo ci) {
		if (soul$lost >= 3) {
			ci.cancel();
		}
	}
}
