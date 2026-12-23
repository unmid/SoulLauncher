package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Combat;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
abstract class InteractionManagerMixin {
	@Inject(method = "attackEntity", at = @At("HEAD"))
	private void soul$attack(PlayerEntity player, Entity target, CallbackInfo ci) {
		Combat.onAttack(target);
	}
}
