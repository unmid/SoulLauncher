package dev.soulclient.hud;

import dev.soulclient.hud.core.HudData;
import dev.soulclient.hud.core.HudGfx;
import dev.soulclient.hud.core.SoulHudApi;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;

/**
 * Soul HUD (Minecraft 1.21.x, yarn names): draggable minimal modules —
 * FPS, CPS, keystrokes, coordinates, armor, ping, clock, server — with a
 * layout editor. F6 hides/shows everything. All logic lives in
 * {@code dev.soulclient.hud.core}; this class only adapts Minecraft.
 */
public class SoulHud implements ClientModInitializer {

    private static KeyBinding toggleKey;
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
            MinecraftClient client = MinecraftClient.getInstance();
            client.setScreen(new HudEditorScreen(client.currentScreen));
        };
        visible = SoulHudApi.visible;

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.wasPressed()) {
                toggle();
            }
            Features.tick(client);
        });

        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.options.hudHidden) {
                return;
            }
            SoulHudApi.render(new Gfx(context), DATA,
                    context.getScaledWindowWidth(), context.getScaledWindowHeight());
        });
    }

    // ---------------------------------------------------------------------

    static final class Gfx implements HudGfx {
        private static final EquipmentSlot[] ARMOR = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        private final DrawContext ctx;

        Gfx(DrawContext ctx) {
            this.ctx = ctx;
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int argb) {
            ctx.fill(x1, y1, x2, y2, argb);
        }

        @Override
        public void text(String s, int x, int y, int argb, boolean shadow) {
            ctx.drawText(MinecraftClient.getInstance().textRenderer, s, x, y, argb, shadow);
        }

        @Override
        public int width(String s) {
            return MinecraftClient.getInstance().textRenderer.getWidth(s);
        }

        @Override
        public boolean armorItem(int slot, int x, int y) {
            var player = MinecraftClient.getInstance().player;
            if (player == null) {
                return false;
            }
            ItemStack stack = player.getEquippedStack(ARMOR[slot]);
            if (stack.isEmpty()) {
                return false;
            }
            ctx.drawItem(stack, x, y);
            return true;
        }
    }

    static final class Data implements HudData {
        private static MinecraftClient mc() {
            return MinecraftClient.getInstance();
        }

        @Override
        public boolean inWorld() {
            return mc().player != null && mc().world != null;
        }

        @Override
        public int fps() {
            return mc().getCurrentFps();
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
            return mc().player == null ? 0 : mc().player.getYaw();
        }

        @Override
        public int ping() {
            var client = mc();
            if (client.player == null || client.getNetworkHandler() == null || client.isInSingleplayer()) {
                return -1;
            }
            PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
            return entry == null ? -1 : entry.getLatency();
        }

        @Override
        public boolean forward() {
            return mc().options.forwardKey.isPressed();
        }

        @Override
        public boolean back() {
            return mc().options.backKey.isPressed();
        }

        @Override
        public boolean left() {
            return mc().options.leftKey.isPressed();
        }

        @Override
        public boolean right() {
            return mc().options.rightKey.isPressed();
        }

        @Override
        public boolean jump() {
            return mc().options.jumpKey.isPressed();
        }

        @Override
        public boolean attack() {
            return mc().options.attackKey.isPressed();
        }

        @Override
        public boolean use() {
            return mc().options.useKey.isPressed();
        }

        @Override
        public String armorText(int slot) {
            var player = mc().player;
            if (player == null) {
                return null;
            }
            ItemStack stack = player.getEquippedStack(Gfx.ARMOR[slot]);
            if (stack.isEmpty()) {
                return null;
            }
            if (!stack.isDamageable()) {
                return stack.getCount() > 1 ? Integer.toString(stack.getCount()) : "";
            }
            return Integer.toString(stack.getMaxDamage() - stack.getDamage());
        }

        @Override
        public String server() {
            var client = mc();
            if (client.world == null) {
                return null;
            }
            if (client.isInSingleplayer()) {
                return "Singleplayer";
            }
            ServerInfo info = client.getCurrentServerEntry();
            return info == null ? null : info.address;
        }
    }
}
