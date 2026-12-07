package dev.soulclient.hud;

import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.hud.mixin.SimpleOptionAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.SimpleOption;

/**
 * PvP features, applied only when their switch changes so they never fight
 * settings the player changes by hand.
 */
final class Features {
    private static final double FULLBRIGHT_GAMMA = 16.0;
    private static Boolean lastSprint;
    private static Boolean lastBright;

    private Features() {
    }

    static void tick(MinecraftClient client) {
        if (client.options == null) {
            return;
        }
        // Toggle Sprint: Minecraft's own "Sprint: Toggle" option.
        boolean sprint = SoulHudApi.feature("togglesprint");
        if (lastSprint == null ? sprint : lastSprint != sprint) {
            client.options.getSprintToggled().setValue(sprint);
        }
        lastSprint = sprint;

        // Fullbright: gamma far past the slider maximum; the player's own
        // brightness is remembered and put back when it's turned off.
        boolean bright = SoulHudApi.feature("fullbright");
        SimpleOption<Double> gamma = client.options.getGamma();
        if (bright) {
            boolean enabledNow = lastBright != null && !lastBright;
            if ((enabledNow || SoulHudApi.savedGamma < 0) && gamma.getValue() <= 1.0) {
                SoulHudApi.savedGamma = gamma.getValue();
                SoulHudApi.save();
            }
            if (gamma.getValue() != FULLBRIGHT_GAMMA) {
                ((SimpleOptionAccessor) (Object) gamma).soulhud$setRawValue(FULLBRIGHT_GAMMA);
            }
        } else if (Boolean.TRUE.equals(lastBright)) {
            double back = SoulHudApi.savedGamma >= 0 && SoulHudApi.savedGamma <= 1 ? SoulHudApi.savedGamma : 0.5;
            gamma.setValue(back);
            SoulHudApi.savedGamma = -1;
            SoulHudApi.save();
        }
        lastBright = bright;
    }
}
