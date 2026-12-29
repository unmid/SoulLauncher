package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.SoulPvp;
import dev.soulclient.pvp.ui.SoulPauseScreen;
import dev.soulclient.pvp.ui.SoulTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.world.ClientWorld;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Shadow
	public ClientWorld world;
	@Shadow
	public Screen screen;
	@Shadow
	public GameOptions options;
	@Shadow
	public GameGui gui;

	@ModifyVariable(method = "openScreen", at = @At("HEAD"), argsOnly = true)
	private Screen soul$screens(Screen next) {
		if (next == null && world == null || next != null && next.getClass() == TitleScreen.class) {
			options.debugEnabled = false;
			gui.getChat().clear();
			return new SoulTitleScreen();
		}
		return next != null && next.getClass() == GameMenuScreen.class ? new SoulPauseScreen() : next;
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void soul$tick(CallbackInfo ci) {
		SoulPvp.tick((Minecraft) (Object) this);
	}

	@Inject(method = "getMaxFramerate", at = @At("HEAD"), cancellable = true)
	private void soul$framerate(CallbackInfoReturnable<Integer> cir) {
		if (!Display.isActive()) {
			cir.setReturnValue(Math.min(options.fpsLimit, (int) Cfg.BACKGROUND_FPS.get()));
		} else if (world == null && screen != null) {
			cir.setReturnValue((int) Cfg.MENU_FPS.get());
		}
	}

	@ModifyArg(method = "initDisplay", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;setTitle(Ljava/lang/String;)V", remap = false))
	private String soul$title(String title) {
		return "Soul Client 1.8.9";
	}

	@Inject(method = "initIcon", at = @At("TAIL"))
	private void soul$icon(CallbackInfo ci) {
		SoulPvp.windowIcon();
	}
}
