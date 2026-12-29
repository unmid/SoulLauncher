package dev.soulclient.pvp.mixin;

import dev.soulclient.pvp.Cfg;
import dev.soulclient.pvp.SoulPvp;
import dev.soulclient.pvp.hud.Overlay;
import dev.soulclient.pvp.hypixel.Game;
import dev.soulclient.pvp.ui.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameGui.class)
abstract class GameGuiMixin {
	@Inject(method = "render", at = @At("TAIL"))
	private void soul$hud(float tickDelta, CallbackInfo ci) {
		SoulPvp.renderHud(Minecraft.getInstance());
	}

	@Inject(method = "setTitles", at = @At("HEAD"))
	private void soul$title(String title, String subtitle, int in, int stay, int out, CallbackInfo ci) {
		if (title != null || subtitle != null) {
			Game.onTitle(title, subtitle);
		}
	}

	@Inject(method = "hasCrosshair", at = @At("RETURN"), cancellable = true)
	private void soul$crosshair(CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && Cfg.CROSSHAIR.index() != 0) {
			Overlay.crosshairDue = Minecraft.getInstance().options.perspective == 0;
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
	private void soul$scoreboard(ScoreboardObjective objective, Window window, CallbackInfo ci) {
		if (Cfg.SCOREBOARD.index() != 0) {
			if (Cfg.SCOREBOARD.index() == 1) {
				Draw.scale(window.getScale());
				Overlay.scoreboard(objective, window.getWidth(), window.getHeight());
			}
			ci.cancel();
		}
	}
}
