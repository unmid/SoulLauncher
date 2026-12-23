package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.World;
import net.minecraft.world.dimension.Dimension;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(World.class)
abstract class WorldMixin {
	private static final long[] SOUL$TIMES = {0, 1000, 6000, 12600, 18000};

	@Shadow
	@Final
	public Dimension dimension;

	/** Sky and light on this screen only; the server's clock is untouched. */
	@Inject(method = "getTimeOfDay(F)F", at = @At("HEAD"), cancellable = true)
	private void soul$time(float tickDelta, CallbackInfoReturnable<Float> cir) {
		if (Cfg.TIME.index() != 0 && (Object) this instanceof ClientWorld) {
			cir.setReturnValue(dimension.getTimeOfDay(SOUL$TIMES[Cfg.TIME.index()], tickDelta));
		}
	}

	@Inject(method = {"getRain", "getThunder"}, at = @At("HEAD"), cancellable = true)
	private void soul$weather(float tickDelta, CallbackInfoReturnable<Float> cir) {
		if (Cfg.NO_WEATHER.on() && (Object) this instanceof ClientWorld) {
			cir.setReturnValue(0f);
		}
	}
}
