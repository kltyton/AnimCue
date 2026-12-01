package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** MC 1.20.1 TickRate compatibility shim (TickRateManager was introduced in 1.20.3+). */
public final class TickRateCompat {
    private TickRateCompat() {}

    public static float tickRate(Level level) {
        return 20.0F;
    }

    public static boolean isFrozen(Level level) {
        return false;
    }

    public static boolean isSteppingForward(Level level) {
        return false;
    }

    public static boolean isEntityFrozen(Level level, Entity entity) {
        return false;
    }
}
