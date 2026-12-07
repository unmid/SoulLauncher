package dev.soulclient.hud;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Version shim (1.20.1): screens only paint a background when they ask for one. */
abstract class HudEditorBase extends Screen {
    protected HudEditorBase(Text title) {
        super(title);
    }
}
