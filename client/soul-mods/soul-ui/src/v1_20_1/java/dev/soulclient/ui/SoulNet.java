package dev.soulclient.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

/** Connect-to-server adapter (Minecraft 1.20.1: no cookies, boolean server type). */
public final class SoulNet {

    private SoulNet() {
    }

    public static void join(Screen parent, String name, String address) {
        MinecraftClient client = MinecraftClient.getInstance();
        ServerAddress parsed = ServerAddress.parse(address);
        ServerInfo info = new ServerInfo(name, address, false);
        ConnectScreen.connect(parent, client, parsed, info, false);
    }
}
