package dev.soulclient.hud;

import dev.soulclient.hud.core.HudEditor;
import dev.soulclient.hud.core.SoulHudApi;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Layout editor (Minecraft 1.21.x). All behaviour lives in {@link HudEditor}. */
public class HudEditorScreen extends HudEditorBase {
    private final Screen parent;
    private final HudEditor editor = new HudEditor();

    public HudEditorScreen(Screen parent) {
        super(Text.literal("Edit HUD"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        SoulHudApi.editing = true;
        int w = 92;
        int y = this.height - 26;
        addDrawableChild(ButtonWidget.builder(Text.literal("Reset layout"), b -> SoulHudApi.resetLayout())
                .dimensions(this.width / 2 - w - 3, y, w, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(this.width / 2 + 3, y, w, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long window = MinecraftClient.getInstance().getWindow().getHandle();
        boolean left = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        // A click that starts on the buttons row belongs to the buttons; a
        // drag already in progress may pass over it.
        boolean free = editor.dragging() || mouseY < this.height - 30;
        editor.render(new SoulHud.Gfx(ctx), SoulHud.DATA, this.width, this.height, mouseX, mouseY,
                left && free, right && free);
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        editor.close();
        SoulHudApi.editing = false;
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void removed() {
        SoulHudApi.editing = false;
    }
}
