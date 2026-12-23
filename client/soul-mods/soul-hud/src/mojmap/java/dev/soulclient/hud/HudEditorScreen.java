package dev.soulclient.hud;

import dev.soulclient.hud.core.HudEditor;
import dev.soulclient.hud.core.SoulHudApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Layout editor (Minecraft 26.1+). All behaviour lives in {@link HudEditor}. */
public class HudEditorScreen extends Screen {
    private final Screen parent;
    private final HudEditor editor = new HudEditor();

    public HudEditorScreen(Screen parent) {
        super(Minecraft.getInstance(), Minecraft.getInstance().font, Component.literal("Edit HUD"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        SoulHudApi.editing = true;
        int w = 92;
        int y = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("Reset layout"), b -> SoulHudApi.resetLayout())
                .bounds(this.width / 2 - w - 3, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width / 2 + 3, y, w, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // No blur: the whole point is seeing the HUD over the game.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        long window = Minecraft.getInstance().getWindow().handle();
        boolean left = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        boolean free = editor.dragging() || mouseY < this.height - 30;
        editor.render(new SoulHud.Gfx(g), SoulHud.DATA, this.width, this.height, mouseX, mouseY,
                left && free, right && free);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        editor.close();
        SoulHudApi.editing = false;
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void removed() {
        SoulHudApi.editing = false;
    }
}
