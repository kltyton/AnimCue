package com.kltyton.interactiveanimation.client.camera;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Camera collision and occlusion solver (A21).
 *
 * <p>Casts a small multi-corner sweep (mirroring vanilla Minecraft's camera near-plane frustum
 * offsets) from the anchor pivot (typically the player's eye position) toward the desired scene
 * camera position and pulls the camera smoothly forward out of solid walls or ceilings.</p>
 */
public final class CameraCollisionSolver {
    private static final double DEFAULT_MARGIN = 0.14;
    private static final double MIN_CLEARANCE_FRACTION = 0.08;

    private CameraCollisionSolver() {}

    @FunctionalInterface
    public interface RayClipper {
        /**
         * Casts a ray from {@code from} to {@code to}. Returns the hit fraction in {@code [0, 1]}
         * if obstructed, or {@code 1.0} if unobstructed.
         */
        double clipFraction(Vec3 from, Vec3 to);
    }

    /**
     * Resolves camera occlusion against the live Minecraft {@link Level}.
     */
    public static Vec3 resolve(Level level, Entity entity, Vec3 pivot, Vec3 desired, double margin) {
        if (level == null || pivot == null || desired == null) return desired;
        return resolveWithClipper(pivot, desired, margin, (from, to) -> {
            HitResult hit = level.clip(new ClipContext(
                    from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() == HitResult.Type.MISS) return 1.0;
            double total = from.distanceTo(to);
            if (total <= 1e-6) return 1.0;
            return Math.max(0.0, Math.min(1.0, hit.getLocation().distanceTo(from) / total));
        });
    }

    public static Vec3 resolve(Level level, Entity entity, Vec3 pivot, Vec3 desired) {
        return resolve(level, entity, pivot, desired, DEFAULT_MARGIN);
    }

    /**
     * Pure geometric multi-corner sweep solver (testable without a live Minecraft world).
     */
    public static Vec3 resolveWithClipper(Vec3 pivot, Vec3 desired, double margin, RayClipper clipper) {
        if (pivot == null || desired == null || clipper == null) return desired;
        Vec3 delta = desired.subtract(pivot);
        double dist = delta.length();
        if (dist <= 1e-4) return desired;

        double safeMargin = Math.max(0.02, margin);
        Vec3 dir = delta.scale(1.0 / dist);
        // Orthonormal basis perpendicular to camera ray for near-plane corner offsets.
        Vec3 upHint = Math.abs(dir.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right = dir.cross(upHint).normalize();
        Vec3 up = right.cross(dir).normalize();

        double cornerOffset = Math.min(0.10, safeMargin * 0.7);
        double[][] offsets = {
                {0.0, 0.0},
                {cornerOffset, cornerOffset},
                {-cornerOffset, cornerOffset},
                {cornerOffset, -cornerOffset},
                {-cornerOffset, -cornerOffset}
        };

        double minFraction = 1.0;
        for (double[] off : offsets) {
            Vec3 shift = right.scale(off[0]).add(up.scale(off[1]));
            double frac = clipper.clipFraction(pivot.add(shift), desired.add(shift));
            if (Double.isFinite(frac) && frac < minFraction) {
                minFraction = Math.max(0.0, frac);
            }
        }
        if (minFraction >= 0.9999) {
            return desired;
        }
        double hitDistance = minFraction * dist;
        double pulledDistance = Math.max(dist * MIN_CLEARANCE_FRACTION, hitDistance - safeMargin);
        pulledDistance = Math.min(pulledDistance, hitDistance);
        return pivot.add(dir.scale(Math.max(0.0, pulledDistance)));
    }
}
