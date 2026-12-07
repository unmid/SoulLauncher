package dev.soulclient.hud.core;

/** Live game values the modules read; one small adapter per Minecraft mapping. */
public interface HudData {
    boolean inWorld();

    int fps();

    double x();

    double y();

    double z();

    /** Player yaw in degrees (Minecraft convention: 0 = south, 90 = west). */
    float yaw();

    /** Latency in ms, or -1 when unknown (singleplayer / not connected). */
    int ping();

    boolean forward();

    boolean back();

    boolean left();

    boolean right();

    boolean jump();

    boolean attack();

    boolean use();

    /** Remaining durability of armor {@code slot}, or null when empty / unbreakable. */
    String armorText(int slot);

    /** Server address, "Singleplayer", or null in menus. */
    String server();
}
