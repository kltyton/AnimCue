package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.level.Level;

/** Version-isolated level & entity queries for Minecraft 1.20.1 & 1.21.1. */
public final class MolangLevelCompat {
    private MolangLevelCompat() {}

    public static long dayTime(Level level) {
        return level == null ? 0L : level.getDayTime();
    }

    public static boolean isDay(Level level) {
        return level != null && level.isDay();
    }

    public static int moonPhase(Level level, BlockPos pos) {
        return level == null ? 0 : level.getMoonPhase();
    }

    public static float moonBrightness(Level level, BlockPos pos) {
        return level == null ? 0.0F : level.getMoonBrightness();
    }

    public static boolean isInContactWithWater(Entity entity) {
        return entity != null && entity.isInWaterRainOrBubble();
    }

    public static boolean hasOwner(Entity entity) {
        return entity instanceof OwnableEntity own && own.getOwnerUUID() != null;
    }

    public static boolean isSaddled(Entity entity) {
        return entity instanceof Saddleable saddle && saddle.isSaddled();
    }
}
