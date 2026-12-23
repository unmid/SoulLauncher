package dev.soulclient.pvp.ui;

import dev.soulclient.hud.core.HudEditor;
import dev.soulclient.hud.core.SoulHudApi;
import dev.soulclient.pvp.hud.McGfx;
import dev.soulclient.pvp.hud.McData;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.Window;
import org.lwjgl.input.Mouse;

/** Drag-and-drop HUD layout. Runs in GUI units because that is where the HUD lives. */
public final class HudEditScreen extends Screen {
	private final Screen parent;
	private final HudEditor editor = new HudEditor();

	public HudEditScreen(Screen parent) {
		this.parent = parent;
	}

	@Override
	public void init() {
		SoulHudApi.editing = true;
	}

	@Override
	public void render(int mouseX, int mouseY, float tickDelta) {
		Draw.scale(new Window(minecraft).getScale());
		editor.render(McGfx.INSTANCE, McData.INSTANCE, width, height, mouseX, mouseY, Mouse.isButtonDown(0), Mouse.isButtonDown(1));
	}

	@Override
	protected void keyPressed(char chr, int key) {
		if (key == 1) {
			minecraft.openScreen(parent);
			if (minecraft.screen == null) {
				minecraft.lockMouse();
			}
		}
	}

	@Override
	public void removed() {
		SoulHudApi.editing = false;
		editor.close();
	}

	@Override
	public boolean shouldPauseGame() {
		return false;
	}
}
