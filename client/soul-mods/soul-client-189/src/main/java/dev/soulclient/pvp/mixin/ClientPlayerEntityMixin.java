package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Without internet we still look like ourselves, not like Steve. */
@Mixin(ClientPlayerEntity.class)
abstract class ClientPlayerEntityMixin {
	@Shadow
	public abstract boolean hasSkinTexture();

	private boolean soul$useSaved() {
		return (Object) this == Minecraft.getInstance().player && Mc.haveSkin() && !hasSkinTexture();
	}

	@Inject(method = "getSkinTextureLocation()Lnet/minecraft/resource/Identifier;", at = @At("HEAD"), cancellable = true)
	private void soul$skin(CallbackInfoReturnable<Identifier> cir) {
		if (soul$useSaved()) {
			cir.setReturnValue(Mc.skin());
		}
	}

	@Inject(method = "getModelType", at = @At("HEAD"), cancellable = true)
	private void soul$arms(CallbackInfoReturnable<String> cir) {
		if (soul$useSaved()) {
			cir.setReturnValue(Mc.slim() ? "slim" : "default");
		}
	}
}
