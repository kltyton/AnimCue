package com.kltyton.interactiveanimation.client.compat.ecosystem;

import net.bettercombat.api.MinecraftClient_BetterCombat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Client-only Better Combat active-swing query and upswing cancellation helper.
 * Isolated in the client package so dedicated servers never load client classes.
 */
public final class BetterCombatClientBridge {
    private BetterCombatClientBridge() {}

    public static boolean isLocalAttacking(Entity entity) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player != entity) return false;
            if (mc instanceof MinecraftClient_BetterCombat bc) {
                return bc.getUpswingTicks() > 0 || bc.isWeaponSwingInProgress();
            }
        } catch (LinkageError | RuntimeException ignored) {}
        return false;
    }

    public static void cancelLocalUpswing(Entity entity) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player != entity) return;
            if (mc instanceof MinecraftClient_BetterCombat bc
                    && (bc.getUpswingTicks() > 0 || bc.isWeaponSwingInProgress())) {
                bc.cancelUpswing();
                // Fallback safety if an unknown Better Combat fork left upswingTicks > 0 after cancelUpswing():
                if (bc.getUpswingTicks() > 0 && mc.player != null) {
                    mc.player.resetAttackStrengthTicker();
                }
            }
        } catch (LinkageError | RuntimeException ignored) {}
    }
}
