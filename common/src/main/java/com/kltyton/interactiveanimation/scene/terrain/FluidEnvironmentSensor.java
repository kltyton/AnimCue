package com.kltyton.interactiveanimation.scene.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Fluid environment sensor for underwater, floating, and hazardous-fluid interactive scenes (A14).
 */
public final class FluidEnvironmentSensor {
    public enum FluidKind {
        NONE,
        WATER,
        LAVA,
        OTHER
    }

    public record FluidSample(FluidKind kind, double immersionDepth, double surfaceY,
                              boolean submergedEyes, boolean hazardous) {
        public static final FluidSample DRY = new FluidSample(FluidKind.NONE, 0.0, Double.NaN, false, false);

        public boolean inFluid() {
            return kind != FluidKind.NONE && immersionDepth > 1.0e-4;
        }
    }

    private FluidEnvironmentSensor() {}

    public static FluidSample sample(Level level, Vec3 footPos, double entityHeight) {
        if (level == null || footPos == null) return FluidSample.DRY;
        double safeHeight = Math.max(0.4, entityHeight);
        int bx = (int) Math.floor(footPos.x);
        int bz = (int) Math.floor(footPos.z);
        int minY = (int) Math.floor(footPos.y);
        int maxY = (int) Math.floor(footPos.y + safeHeight + 1.0);

        FluidKind foundKind = FluidKind.NONE;
        double highestSurface = Double.NaN;
        for (int y = maxY; y >= minY; y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            FluidState fluid = level.getFluidState(pos);
            if (fluid.isEmpty()) continue;
            FluidKind k = classify(fluid);
            double surface = y + fluid.getHeight(level, pos);
            if (surface > footPos.y + 1.0e-4) {
                foundKind = k;
                highestSurface = surface;
                break;
            }
        }
        if (foundKind == FluidKind.NONE || Double.isNaN(highestSurface)) return FluidSample.DRY;
        double depth = Math.max(0.0, highestSurface - footPos.y);
        boolean submergedEyes = highestSurface >= footPos.y + safeHeight * 0.85;
        boolean hazardous = foundKind == FluidKind.LAVA;
        return new FluidSample(foundKind, depth, highestSurface, submergedEyes, hazardous);
    }

    public static FluidSample sample(Entity entity) {
        if (entity == null || entity.level() == null) return FluidSample.DRY;
        return sample(entity.level(), entity.position(), entity.getBbHeight());
    }

    /**
     * Computes a buoyancy-stabilized vertical coordinate for floating/swimming entities so water scenes
     * neither sink below seabed nor pop abruptly out of water.
     */
    public static double computeBuoyantY(double desiredY, FluidSample fluid, double entityHeight,
                                         double preferredImmersionRatio) {
        if (fluid == null || fluid.kind() != FluidKind.WATER || Double.isNaN(fluid.surfaceY())) {
            return desiredY;
        }
        double clampedRatio = Math.max(0.0, Math.min(1.0, preferredImmersionRatio));
        double targetFloatY = fluid.surfaceY() - Math.max(0.4, entityHeight) * clampedRatio;
        // Blend gently toward natural water surface when entity is floating near surface.
        if (Math.abs(desiredY - targetFloatY) <= 0.75) {
            return desiredY + (targetFloatY - desiredY) * 0.5;
        }
        return desiredY;
    }

    private static FluidKind classify(FluidState state) {
        if (state.is(FluidTags.LAVA)) return FluidKind.LAVA;
        if (state.is(FluidTags.WATER)) return FluidKind.WATER;
        return FluidKind.OTHER;
    }
}
