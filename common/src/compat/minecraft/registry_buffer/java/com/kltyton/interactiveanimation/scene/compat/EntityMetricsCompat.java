package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Version-isolated entity & player metrics helper for Minecraft 1.21.1+ (including 26.x). */
public final class EntityMetricsCompat {
    private EntityMetricsCompat() {}

    public static float entityScale(Entity entity) {
        return entity instanceof LivingEntity living ? Math.max(0.0625F, living.getScale()) : 1.0F;
    }

    public static int itemMaxUseDuration(LivingEntity living, ItemStack stack) {
        return living == null || stack == null || stack.isEmpty() ? 0 : stack.getUseDuration(living);
    }

    public static int playerLatencyMs(ServerPlayer player) {
        if (player == null || player.connection == null) return 0;
        return Math.max(0, player.connection.latency());
    }

    public static boolean isPositionLoaded(ServerLevel level, BlockPos pos) {
        return level != null && pos != null && level.isLoaded(pos);
    }
}
