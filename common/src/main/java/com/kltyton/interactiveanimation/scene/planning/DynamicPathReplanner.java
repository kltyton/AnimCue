package com.kltyton.interactiveanimation.scene.planning;

import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import com.kltyton.interactiveanimation.scene.terrain.FluidEnvironmentSensor;
import com.kltyton.interactiveanimation.scene.terrain.VoxelShapeScanner;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Dynamic mid-scene local path replanner (A12).
 * When an unexpected block, step, or fluid hazard appears along an active animation path,
 * searches angled lateral/stepped bypass candidates and returns the lowest-deviation clear waypoint.
 */
public final class DynamicPathReplanner {
    private static final double[] DETOUR_ANGLES_DEG = {0.0, 25.0, -25.0, 50.0, -50.0, 80.0, -80.0};

    public record PathResult(Vec3 nextPosition, boolean replanned, boolean blocked, double lateralAngleDeg) {}

    private DynamicPathReplanner() {}

    public static PathResult solveStep(Level level, Entity entity, Vec3 from, Vec3 desiredTo,
                                       double maxStepUp, boolean avoidHazardousFluids) {
        if (level == null || entity == null || from == null || desiredTo == null) {
            return new PathResult(desiredTo, false, false, 0.0);
        }
        Vec3 delta = desiredTo.subtract(from);
        if (delta.lengthSqr() < 1.0e-7) return new PathResult(desiredTo, false, false, 0.0);

        // Fast path: direct step is clear and safe.
        if (isWaypointSafe(level, entity, from, desiredTo, avoidHazardousFluids)) {
            return new PathResult(desiredTo, false, false, 0.0);
        }

        // Try stepped/angled bypasses ordered by minimal deviation from authored direction.
        for (double deg : DETOUR_ANGLES_DEG) {
            Vec3 rotated = rotateYaw(delta, deg);
            Vec3 candidate = from.add(rotated);
            if (maxStepUp > 0.0) {
                VoxelShapeScanner.SurfaceSample step = VoxelShapeScanner.findSupportSurface(
                        level, candidate.x, candidate.y, candidate.z, maxStepUp, 0.75);
                if (step.hasSupport() && step.worldTopY() > candidate.y + 1.0e-4) {
                    candidate = new Vec3(candidate.x, step.worldTopY(), candidate.z);
                }
            }
            if (isWaypointSafe(level, entity, from, candidate, avoidHazardousFluids)) {
                return new PathResult(candidate, true, false, deg);
            }
        }
        return new PathResult(from, false, true, 0.0);
    }

    /** Pure deterministic detour solver for headless tests. */
    public static PathResult solvePure(Vec3 from, Vec3 desiredTo, java.util.function.Predicate<Vec3> isClear) {
        Vec3 delta = desiredTo.subtract(from);
        if (delta.lengthSqr() < 1.0e-7 || isClear.test(desiredTo)) {
            return new PathResult(desiredTo, false, false, 0.0);
        }
        for (double deg : DETOUR_ANGLES_DEG) {
            if (Math.abs(deg) < 1.0e-6) continue;
            Vec3 candidate = from.add(rotateYaw(delta, deg));
            if (isClear.test(candidate)) {
                return new PathResult(candidate, true, false, deg);
            }
        }
        return new PathResult(from, false, true, 0.0);
    }

    private static boolean isWaypointSafe(Level level, Entity entity, Vec3 from, Vec3 to, boolean avoidHazards) {
        if (!SceneCollision.isFreeAt(entity, to)) return false;
        if (!SceneCollision.canApproach(entity, from, to)) return false;
        if (avoidHazards) {
            FluidEnvironmentSensor.FluidSample fluid = FluidEnvironmentSensor.sample(level, to, entity.getBbHeight());
            if (fluid.hazardous()) return false;
        }
        return true;
    }

    private static Vec3 rotateYaw(Vec3 v, double degrees) {
        double rad = Math.toRadians(degrees);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos);
    }
}
