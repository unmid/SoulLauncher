package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.SoulPvp;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.KeyBinding;
import org.apache.commons.lang3.ArrayUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameOptions.class)
abstract class GameOptionsMixin {
	@Shadow
	public KeyBinding[] keyBindings;

	/** Before the file is read, so rebound Soul keys load like any other. */
	@Inject(method = "load", at = @At("HEAD"))
	private void soul$addKeys(CallbackInfo ci) {
		if (!ArrayUtils.contains(keyBindings, SoulPvp.MENU_KEY)) {
			keyBindings = ArrayUtils.addAll(keyBindings, SoulPvp.keys());
		}
	}
}
