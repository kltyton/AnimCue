package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Version-isolated entity & player metrics helper for Minecraft 1.20.1. */
public final class EntityMetricsCompat {
    private EntityMetricsCompat() {}

    public static float entityScale(Entity entity) {
        return 1.0F;
    }

    public static int itemMaxUseDuration(LivingEntity living, ItemStack stack) {
        return stack == null || stack.isEmpty() ? 0 : stack.getUseDuration();
    }

    public static int playerLatencyMs(ServerPlayer player) {
        return player == null ? 0 : Math.max(0, player.latency);
    }

    public static boolean isPositionLoaded(ServerLevel level, BlockPos pos) {
        return level != null && pos != null && level.isLoaded(pos);
    }
}
