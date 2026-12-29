package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.SoulPvp;
import dev.soulclient.pvp.ui.SoulTitleScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisconnectedScreen.class)
abstract class DisconnectedScreenMixin extends Screen {
	@Inject(method = "init", at = @At("TAIL"))
	private void soul$reconnect(CallbackInfo ci) {
		if (SoulPvp.lastServer != null) {
			ButtonWidget back = buttons.get(0);
			buttons.add(new ButtonWidget(77, back.x, back.y + 24, "Reconnect"));
		}
	}

	@Inject(method = "buttonClicked", at = @At("HEAD"))
	private void soul$click(ButtonWidget button, CallbackInfo ci) {
		if (button.id == 77) {
			minecraft.openScreen(new ConnectScreen(new SoulTitleScreen(), minecraft, SoulPvp.lastServer));
		}
	}
}
