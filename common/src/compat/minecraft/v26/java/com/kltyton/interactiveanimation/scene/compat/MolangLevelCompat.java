package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Version-isolated level & entity queries for Minecraft 26.1.2 & 26.2. */
public final class MolangLevelCompat {
    private static final float[] MOON_BRIGHTNESS = {1.0F, 0.75F, 0.5F, 0.25F, 0.0F, 0.25F, 0.5F, 0.75F};

    private MolangLevelCompat() {}

    public static long dayTime(Level level) {
        return level == null ? 0L : level.getDefaultClockTime();
    }

    public static boolean isDay(Level level) {
        return level != null && level.isBrightOutside();
    }

    public static int moonPhase(Level level, BlockPos pos) {
        if (level == null) return 0;
        Vec3 at = pos == null ? Vec3.ZERO : Vec3.atCenterOf(pos);
        return level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, at).index();
    }

    public static float moonBrightness(Level level, BlockPos pos) {
        int phase = Math.floorMod(moonPhase(level, pos), MOON_BRIGHTNESS.length);
        return MOON_BRIGHTNESS[phase];
    }

    public static boolean isInContactWithWater(Entity entity) {
        return entity != null && entity.isInWaterOrRain();
    }

    public static boolean hasOwner(Entity entity) {
        return entity instanceof OwnableEntity own && own.getOwnerReference() != null;
    }

    public static boolean isSaddled(Entity entity) {
        return entity instanceof LivingEntity living && !living.getItemBySlot(EquipmentSlot.SADDLE).isEmpty();
    }
}
