package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.hypixel.Hypixel;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class ClientPlayNetworkHandlerMixin {
	@Inject(method = "handleChatMessage", cancellable = true, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;addMessage(Lnet/minecraft/text/Text;)V"))
	private void soul$chat(ChatMessageS2CPacket packet, CallbackInfo ci) {
		if (Hypixel.onChat(packet.getMessage().getString().replaceAll("\u00a7.", ""))) {
			ci.cancel();
		}
	}
}
