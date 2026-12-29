package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Chat;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatGui.class)
abstract class ChatGuiMixin {
	@Shadow
	public abstract void addMessage(Text message, int id);

	@Inject(method = "addMessage(Lnet/minecraft/text/Text;)V", at = @At("HEAD"), cancellable = true)
	private void soul$chat(Text message, CallbackInfo ci) {
		Text shown = Chat.show(message);
		addMessage(shown, Chat.id());
		ci.cancel();
	}
}
