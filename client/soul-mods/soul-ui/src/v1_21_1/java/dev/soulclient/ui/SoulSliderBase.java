package dev.soulclient.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

/** Version shim: the widget paint hook is `renderWidget` from 1.20.3 on. */
abstract class SoulSliderBase extends SliderWidget {
    protected SoulSliderBase(int x, int y, int w, int h, Text text, double value) {
        super(x, y, w, h, text, value);
    }

    protected abstract void paint(DrawContext g, int mouseX, int mouseY, float delta);

    @Override
    public void renderWidget(DrawContext g, int mouseX, int mouseY, float delta) {
        paint(g, mouseX, mouseY, delta);
    }
}
