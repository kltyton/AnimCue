package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** MC 1.21.1 / 26.1.2 / 26.2 TickRateManager adapter for /tick rate, /tick freeze, and /tick step (A05). */
public final class TickRateCompat {
    private TickRateCompat() {}

    public static float tickRate(Level level) {
        if (level == null) return 20.0F;
        TickRateManager mgr = level.tickRateManager();
        return mgr == null ? 20.0F : Math.max(1.0F, mgr.tickrate());
    }

    public static boolean isFrozen(Level level) {
        if (level == null) return false;
        TickRateManager mgr = level.tickRateManager();
        return mgr != null && mgr.isFrozen();
    }

    public static boolean isSteppingForward(Level level) {
        if (level == null) return false;
        TickRateManager mgr = level.tickRateManager();
        return mgr != null && mgr.isFrozen() && (mgr.runsNormally() || mgr.isSteppingForward());
    }

    public static boolean isEntityFrozen(Level level, Entity entity) {
        if (level == null || entity == null) return false;
        TickRateManager mgr = level.tickRateManager();
        return mgr != null && mgr.isEntityFrozen(entity);
    }
}
