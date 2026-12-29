package dev.soulclient.pvp.hud;

import dev.soulclient.hud.core.HudData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.item.ItemStack;

/** Live game values for the shared HUD modules. */
public final class McData implements HudData {
	public static final McData INSTANCE = new McData();

	private final Minecraft mc = Minecraft.getInstance();

	private McData() {
	}

	public boolean inWorld() { return mc.world != null && mc.player != null; }
	public int fps() { return Minecraft.getCurrentFps(); }
	public double x() { return mc.player.x; }
	public double y() { return mc.player.y; }
	public double z() { return mc.player.z; }
	public float yaw() { return mc.player.yaw; }

	public int ping() {
		if (!inWorld() || mc.isIntegratedServerRunning()) {
			return -1;
		}
		PlayerInfo info = mc.player.networkHandler.getOnlinePlayer(mc.player.getUuid());
		// Hypixel reports 1 ms for everyone; the value measured in the server list is the real one.
		int ping = info == null ? 0 : info.getPing();
		if (ping <= 1 && mc.getCurrentServerEntry() != null) {
			ping = (int) mc.getCurrentServerEntry().ping;
		}
		return ping <= 0 ? -1 : ping;
	}

	public boolean forward() { return mc.options.forwardKey.isPressed(); }
	public boolean back() { return mc.options.backKey.isPressed(); }
	public boolean left() { return mc.options.leftKey.isPressed(); }
	public boolean right() { return mc.options.rightKey.isPressed(); }
	public boolean jump() { return mc.options.jumpKey.isPressed(); }
	public boolean attack() { return mc.options.attackKey.isPressed(); }
	public boolean use() { return mc.options.useKey.isPressed(); }

	/** Slot 0 is the helmet for the HUD; Minecraft counts from the boots. */
	public static ItemStack armor(int slot) {
		return Minecraft.getInstance().player.inventory.getArmor(3 - slot);
	}

	public String armorText(int slot) {
		if (!inWorld()) {
			return null;
		}
		ItemStack s = armor(slot);
		return s == null || !s.isDamageable() ? null : String.valueOf(s.getMaxDamage() - s.getDamage());
	}

	public String server() {
		if (mc.isIntegratedServerRunning()) {
			return "Singleplayer";
		}
		return mc.getCurrentServerEntry() == null ? null : mc.getCurrentServerEntry().ip;
	}
}
