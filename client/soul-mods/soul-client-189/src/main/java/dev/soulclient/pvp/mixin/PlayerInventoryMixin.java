package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Zoom;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.living.player.PlayerInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerInventory.class)
abstract class PlayerInventoryMixin {
	@Shadow
	public PlayerEntity player;

	@Inject(method = "scrollInHotbar", at = @At("HEAD"), cancellable = true)
	private void soul$zoomScroll(int amount, CallbackInfo ci) {
		if (player == Minecraft.getInstance().player && Zoom.scroll(amount)) {
			ci.cancel();
		}
	}
}
