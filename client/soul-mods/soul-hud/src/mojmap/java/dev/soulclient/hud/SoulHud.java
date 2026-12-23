package dev.soulclient.hud;

import dev.soulclient.hud.core.HudData;
import dev.soulclient.hud.core.HudGfx;
import dev.soulclient.hud.core.SoulHudApi;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Soul HUD (Minecraft 26.1+, official names). All logic lives in
 * {@code dev.soulclient.hud.core}; this class only adapts Minecraft.
 */
public class SoulHud implements ClientModInitializer {

    private static KeyMapping toggleKey;
    /** Kept for older soul-ui builds that read this field reflectively. */
    public static boolean visible = true;

    public static void toggle() {
        SoulHudApi.toggle();
        visible = SoulHudApi.visible;
    }

    public static String readouts() {
        return SoulHudApi.readouts();
    }

    static final HudData DATA = new Data();

    @Override
    public void onInitializeClient() {
        toggleKey = HudKey.registerF6();
        SoulHudApi.liveData = DATA;
        SoulHudApi.editorOpener = () -> {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.setScreen(new HudEditorScreen(minecraft.screen));
        };
        visible = SoulHudApi.visible;

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                toggle();
            }
        });

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("soulhud", "overlay"),
                (graphics, tickCounter) -> {
                    if (Minecraft.getInstance().options.hideGui) {
                        return;
                    }
                    SoulHudApi.render(new Gfx(graphics), DATA, graphics.guiWidth(), graphics.guiHeight());
                });
    }

    // ---------------------------------------------------------------------

    static final class Gfx implements HudGfx {
        static final EquipmentSlot[] ARMOR = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        private final GuiGraphicsExtractor g;

        Gfx(GuiGraphicsExtractor g) {
            this.g = g;
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int argb) {
            g.fill(x1, y1, x2, y2, argb);
        }

        @Override
        public void text(String s, int x, int y, int argb, boolean shadow) {
            g.text(Minecraft.getInstance().font, s, x, y, argb, shadow);
        }

        @Override
        public int width(String s) {
            return Minecraft.getInstance().font.width(s);
        }

        @Override
        public boolean armorItem(int slot, int x, int y) {
            var player = Minecraft.getInstance().player;
            if (player == null) {
                return false;
            }
            ItemStack stack = player.getItemBySlot(ARMOR[slot]);
            if (stack.isEmpty()) {
                return false;
            }
            g.item(stack, x, y);
            return true;
        }
    }

    static final class Data implements HudData {
        private static Minecraft mc() {
            return Minecraft.getInstance();
        }

        @Override
        public boolean inWorld() {
            return mc().player != null && mc().level != null;
        }

        @Override
        public int fps() {
            return mc().getFps();
        }

        @Override
        public double x() {
            return mc().player == null ? 0 : mc().player.getX();
        }

        @Override
        public double y() {
            return mc().player == null ? 0 : mc().player.getY();
        }

        @Override
        public double z() {
            return mc().player == null ? 0 : mc().player.getZ();
        }

        @Override
        public float yaw() {
            return mc().player == null ? 0 : mc().player.getYRot();
        }

        @Override
        public int ping() {
            Minecraft minecraft = mc();
            if (minecraft.player == null || minecraft.getConnection() == null || minecraft.isSingleplayer()) {
                return -1;
            }
            PlayerInfo entry = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
            return entry == null ? -1 : entry.getLatency();
        }

        @Override
        public boolean forward() {
            return mc().options.keyUp.isDown();
        }

        @Override
        public boolean back() {
            return mc().options.keyDown.isDown();
        }

        @Override
        public boolean left() {
            return mc().options.keyLeft.isDown();
        }

        @Override
        public boolean right() {
            return mc().options.keyRight.isDown();
        }

        @Override
        public boolean jump() {
            return mc().options.keyJump.isDown();
        }

        @Override
        public boolean attack() {
            return mc().options.keyAttack.isDown();
        }

        @Override
        public boolean use() {
            return mc().options.keyUse.isDown();
        }

        @Override
        public String armorText(int slot) {
            var player = mc().player;
            if (player == null) {
                return null;
            }
            ItemStack stack = player.getItemBySlot(Gfx.ARMOR[slot]);
            if (stack.isEmpty()) {
                return null;
            }
            if (!stack.isDamageableItem()) {
                return stack.getCount() > 1 ? Integer.toString(stack.getCount()) : "";
            }
            return Integer.toString(stack.getMaxDamage() - stack.getDamageValue());
        }

        @Override
        public String server() {
            Minecraft minecraft = mc();
            if (minecraft.level == null) {
                return null;
            }
            if (minecraft.isSingleplayer()) {
                return "Singleplayer";
            }
            ServerData info = minecraft.getCurrentServer();
            return info == null ? null : info.ip;
        }
    }
}
