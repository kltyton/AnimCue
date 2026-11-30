package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Tracks active server-side player attack windows for combat mods (such as Better Combat)
 * whose authoritative server hit pipeline invokes {@link Player#attack(Entity)} without
 * setting vanilla {@code LivingEntity.swinging}.
 */
public final class BetterCombatAttackTracker {
    private static final int MIN_WINDOW_TICKS = 4;
    private static final int MAX_WINDOW_TICKS = 12;
    private static final Map<UUID, AttackWindow> ACTIVE = new ConcurrentHashMap<>();

    private BetterCombatAttackTracker() {}

    private record AttackWindow(ResourceKey<Level> dimension, long untilGameTime) {}

    public static void recordServerAttack(Player player) {
        if (player == null || player.level() == null || player.level().isClientSide()) return;
        float delay = player.getCurrentItemAttackStrengthDelay();
        long duration = Math.max(MIN_WINDOW_TICKS, Math.min(MAX_WINDOW_TICKS, Math.round(delay * 0.5F)));
        recordWindow(player.getUUID(), player.level().dimension(), player.level().getGameTime(), duration);
    }

    public static void recordWindow(UUID playerId, ResourceKey<Level> dimension, long gameTime, long durationTicks) {
        if (playerId == null || durationTicks < 0L) return;
        if (ACTIVE.size() > 256) {
            ACTIVE.entrySet().removeIf(entry -> entry.getValue().untilGameTime < gameTime);
        }
        ACTIVE.put(playerId, new AttackWindow(dimension, gameTime + durationTicks));
    }

    public static boolean isServerAttacking(Entity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide()) return false;
        return isWindowActive(entity.getUUID(), entity.level().dimension(), entity.level().getGameTime());
    }

    public static boolean isWindowActive(UUID playerId, ResourceKey<Level> dimension, long gameTime) {
        if (playerId == null) return false;
        AttackWindow window = ACTIVE.get(playerId);
        if (window == null) return false;
        if (dimension != null && window.dimension != null && !window.dimension.equals(dimension)) {
            ACTIVE.remove(playerId, window);
            return false;
        }
        if (gameTime > window.untilGameTime) {
            ACTIVE.remove(playerId, window);
            return false;
        }
        return true;
    }

    public static void clear(Entity entity) {
        if (entity != null) {
            clear(entity.getUUID());
        }
    }

    public static void clear(UUID playerId) {
        if (playerId != null) {
            ACTIVE.remove(playerId);
        }
    }
}
