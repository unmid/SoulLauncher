package dev.soulclient.hud;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Version shim (1.20.2+): Screen.render paints a blurred background unless told not to. */
abstract class HudEditorBase extends Screen {
    protected HudEditorBase(Text title) {
        super(title);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // No blur / dirt: the whole point is seeing the HUD over the game.
    }
}
