package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.SceneSubject;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Intelligent spatial alignment solver that searches nearby clearance-safe rotations and offsets
 * so multi-actor interactive scenes automatically avoid walls and obstacles instead of failing or clipping.
 */
public final class SpatialPlacementSolver {
    private SpatialPlacementSolver() {}

    public record Options(boolean enabled, double maxSearchRadius, double maxYawSweepDeg,
                          double yawStepDeg, double radialStep) {
        public static final Options DISABLED = new Options(false, 0.0, 0.0, 30.0, 0.5);
        public static final Options DEFAULT = new Options(true, 2.0, 180.0, 22.5, 0.5);

        public Options {
            if (!Double.isFinite(maxSearchRadius) || maxSearchRadius < 0.0) {
                throw new IllegalArgumentException("Invalid maxSearchRadius");
            }
            if (!Double.isFinite(maxYawSweepDeg) || maxYawSweepDeg < 0.0 || maxYawSweepDeg > 180.0) {
                throw new IllegalArgumentException("Invalid maxYawSweepDeg");
            }
            if (!Double.isFinite(yawStepDeg) || yawStepDeg <= 0.0) {
                throw new IllegalArgumentException("Invalid yawStepDeg");
            }
            if (!Double.isFinite(radialStep) || radialStep <= 0.0) {
                throw new IllegalArgumentException("Invalid radialStep");
            }
        }
    }

    /** Sampled local offset (in blocks, scene-space) of one participant that must remain collision-free. */
    public record ParticipantFootprint(Entity entity, Vec3 localOffsetBlocks) {}

    public record Result(boolean relocated, Vec3 origin, float yaw, boolean clear, double displacementCost) {}

    public static Result solve(Level level, Vec3 baseOrigin, float baseYaw,
                               List<ParticipantFootprint> footprints, Options options) {
        return solve(baseOrigin, baseYaw, footprints, options,
                (entity, worldPos) -> level == null || entity == null || SceneCollision.isFreeAt(entity, worldPos));
    }

    /** Testable pure overload taking a custom clearance predicate. */
    public static Result solve(Vec3 baseOrigin, float baseYaw, List<ParticipantFootprint> footprints,
                               Options options, BiPredicate<Entity, Vec3> clearanceCheck) {
        if (options == null || !options.enabled() || footprints == null || footprints.isEmpty()) {
            return new Result(false, baseOrigin, baseYaw, true, 0.0);
        }
        if (allClear(baseOrigin, baseYaw, footprints, clearanceCheck)) {
            return new Result(false, baseOrigin, baseYaw, true, 0.0);
        }

        // 1. Prefer pure yaw rotation in place (smallest disruption to player perception).
        int yawSteps = (int) Math.ceil(options.maxYawSweepDeg() / options.yawStepDeg());
        for (int s = 1; s <= yawSteps; s++) {
            double delta = Math.min(options.maxYawSweepDeg(), s * options.yawStepDeg());
            for (int sign : new int[]{1, -1}) {
                float candidateYaw = baseYaw + (float) (delta * sign);
                if (allClear(baseOrigin, candidateYaw, footprints, clearanceCheck)) {
                    return new Result(true, baseOrigin, candidateYaw, true, delta / 180.0);
                }
            }
        }

        // 2. Search concentric rings around baseOrigin combined with yaw sweep.
        int ringCount = (int) Math.ceil(options.maxSearchRadius() / options.radialStep());
        Result best = null;
        for (int ring = 1; ring <= ringCount; ring++) {
            double r = Math.min(options.maxSearchRadius(), ring * options.radialStep());
            int angleSamples = Math.max(8, ring * 8);
            for (int a = 0; a < angleSamples; a++) {
                double rad = (2.0 * Math.PI * a) / angleSamples;
                Vec3 candidateOrigin = baseOrigin.add(Math.cos(rad) * r, 0.0, Math.sin(rad) * r);
                for (int s = 0; s <= yawSteps; s++) {
                    double delta = Math.min(options.maxYawSweepDeg(), s * options.yawStepDeg());
                    int[] signs = s == 0 ? new int[]{1} : new int[]{1, -1};
                    for (int sign : signs) {
                        float candidateYaw = baseYaw + (float) (delta * sign);
                        if (!allClear(candidateOrigin, candidateYaw, footprints, clearanceCheck)) continue;
                        double cost = r + (delta / 180.0) * 0.6;
                        if (best == null || cost < best.displacementCost()) {
                            best = new Result(true, candidateOrigin, candidateYaw, true, cost);
                        }
                    }
                }
            }
            if (best != null) return best;
        }
        return new Result(false, baseOrigin, baseYaw, false, Double.POSITIVE_INFINITY);
    }

    private static boolean allClear(Vec3 origin, float yaw, List<ParticipantFootprint> footprints,
                                    BiPredicate<Entity, Vec3> clearanceCheck) {
        var frame = new SceneSubject.Frame(origin, yaw);
        for (ParticipantFootprint fp : footprints) {
            Vec3 worldPos = frame.offset(fp.localOffsetBlocks());
            if (!clearanceCheck.test(fp.entity(), worldPos)) {
                return false;
            }
        }
        return true;
    }
}
