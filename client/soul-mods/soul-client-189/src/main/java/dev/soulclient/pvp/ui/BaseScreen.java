package dev.soulclient.pvp.ui;

import dev.soulclient.pvp.SoulPvp;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Mouse;

/** Turns this Minecraft version's screen events into the ones Soul screens use. */
abstract class BaseScreen extends Screen {
	static final int ESC = 1;
	static final int BACKSPACE = 14;
	static final int ENTER = 28;
	/** Whatever key opens the Soul menu. */
	static final int MENU = 9999;

	abstract void start();

	abstract void frame();

	abstract void pressed(int button);

	void released() {
	}

	void wheel(float up) {
	}

	/** A character, one of the keys above, or both. */
	abstract void typed(char chr, int key);

	void gone() {
	}

	boolean pauses() {
		return true;
	}

	@Override
	public final void init() {
		start();
	}

	@Override
	public final void render(int mouseX, int mouseY, float tickDelta) {
		frame();
	}

	@Override
	protected final void mouseClicked(int mouseX, int mouseY, int button) {
		pressed(button);
	}

	@Override
	protected final void mouseReleased(int mouseX, int mouseY, int button) {
		released();
	}

	@Override
	public final void handleMouse() {
		super.handleMouse();
		int wheel = Mouse.getEventDWheel();
		if (wheel != 0) {
			wheel(wheel);
		}
	}

	@Override
	protected final void keyPressed(char chr, int key) {
		typed(chr, key == SoulPvp.MENU_KEY.getKeyCode() ? MENU : key);
	}

	@Override
	public final void removed() {
		gone();
	}

	@Override
	public final boolean shouldPauseGame() {
		return pauses();
	}
}
