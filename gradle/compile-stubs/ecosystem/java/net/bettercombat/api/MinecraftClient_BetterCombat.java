package net.bettercombat.api;

public interface MinecraftClient_BetterCombat {
    int getUpswingTicks();

    float getSwingProgress();

    boolean isWeaponSwingInProgress();

    void cancelUpswing();
}
