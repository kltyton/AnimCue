package com.kltyton.interactiveanimation.scene.terrain;

import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * World-aware motion corrector combining exact {@link VoxelShapeScanner} step/ceiling geometry,
 * {@link FluidEnvironmentSensor} water/lava awareness, cliff-drop protection, and dynamic entity soft push-out (A10/A11/A14).
 */
public final class WorldMotionCorrector {
    public enum Adjustment {
        VOXEL_STEP_UP,
        VOXEL_GROUND_SNAP,
        CEILING_CLAMPED,
        HAZARD_AVOIDED,
        CLIFF_CLAMPED,
        FLUID_BUOYANCY,
        ENTITY_PUSHOUT
    }

    public record Policy(boolean enabled, boolean stepUpSlabsAndStairs, double maxStepUp, double maxStepDown,
                         boolean enforceCeilingClearance, boolean avoidHazardousFluids,
                         boolean enableFluidBuoyancy, double preferredWaterImmersion,
                         boolean preventCliffDrop, double maxAllowedDrop,
                         boolean entitySoftPushout, double pushoutStrength) {
        public static final Policy DISABLED = new Policy(false, false, 0.0, 0.0, false, false, false, 0.5, false, 0.0, false, 0.0);
        public static final Policy DEFAULT = new Policy(true, true, 0.65, 0.75, true, true, true, 0.55, false, 3.0, true, 0.35);
        public static final Policy STRICT_SAFE = new Policy(true, true, 0.65, 0.75, true, true, true, 0.55, true, 2.0, true, 0.45);
    }

    public record Result(Vec3 adjustedPosition, boolean corrected, Set<Adjustment> adjustments) {
        public Result {
            adjustments = Set.copyOf(adjustments == null ? Set.of() : adjustments);
        }
    }

    private WorldMotionCorrector() {}

    /** Corrects a live entity movement step against VoxelShape terrain, ceiling, fluids, cliffs, and bystander entities. */
    public static Result correctStep(Level level, Entity entity, Vec3 from, Vec3 desiredTo,
                                     Set<Entity> sceneParticipants, Policy policy) {
        if (policy == null || !policy.enabled() || level == null || entity == null || desiredTo == null) {
            return new Result(desiredTo, false, Set.of());
        }
        Vec3 start = from != null ? from : entity.position();
        Vec3 candidate = desiredTo;
        EnumSet<Adjustment> adjustments = EnumSet.noneOf(Adjustment.class);

        // 1. VoxelShape-aware step-up / slab / stair traversal (preserving accumulated elevation on consecutive steps)
        if (policy.stepUpSlabsAndStairs()) {
            Vec3 stepTarget = candidate.y < start.y - 1.0e-4
                    ? new Vec3(candidate.x, start.y, candidate.z) : candidate;
            Vec3 stepped = SceneCollision.resolveStepAndSlide(
                    entity, start, stepTarget, policy.maxStepUp(), policy.maxStepDown(), true);
            if (stepped.y > start.y + 1.0e-4) {
                adjustments.add(Adjustment.VOXEL_STEP_UP);
            }
            VoxelShapeScanner.SurfaceSample support = VoxelShapeScanner.findSupportSurface(
                    level, stepped.x, stepped.y, stepped.z, policy.maxStepUp(), policy.maxStepDown());
            if (support.hasSupport() && support.kind() != VoxelShapeScanner.SurfaceKind.PASSABLE) {
                double deltaY = support.worldTopY() - stepped.y;
                if ((deltaY > 1.0e-4 && deltaY <= policy.maxStepUp() + 1.0e-4)
                        || (deltaY < -1.0e-4 && -deltaY <= policy.maxStepDown() + 1.0e-4)) {
                    Vec3 snapped = new Vec3(stepped.x, support.worldTopY(), stepped.z);
                    if (SceneCollision.isFreeAt(entity, snapped)) {
                        stepped = snapped;
                        adjustments.add(deltaY > 0.0 ? Adjustment.VOXEL_STEP_UP : Adjustment.VOXEL_GROUND_SNAP);
                    }
                }
            }
            candidate = stepped;
        }

        // 2. Ceiling clearance clamping
        if (policy.enforceCeilingClearance()) {
            double clearance = VoxelShapeScanner.measureCeilingClearance(level, candidate, entity.getBbHeight() + 0.5);
            if (clearance < entity.getBbHeight() - 1.0e-3) {
                candidate = new Vec3(start.x, start.y, start.z);
                adjustments.add(Adjustment.CEILING_CLAMPED);
            }
        }

        // 3. Fluid environment awareness (lava hazard avoidance + water buoyancy stabilization)
        FluidEnvironmentSensor.FluidSample fluid = FluidEnvironmentSensor.sample(level, candidate, entity.getBbHeight());
        if (policy.avoidHazardousFluids() && fluid.hazardous()) {
            candidate = start;
            adjustments.add(Adjustment.HAZARD_AVOIDED);
        } else if (policy.enableFluidBuoyancy() && fluid.kind() == FluidEnvironmentSensor.FluidKind.WATER) {
            double buoyantY = FluidEnvironmentSensor.computeBuoyantY(
                    candidate.y, fluid, entity.getBbHeight(), policy.preferredWaterImmersion());
            if (Math.abs(buoyantY - candidate.y) > 1.0e-4) {
                Vec3 floated = new Vec3(candidate.x, buoyantY, candidate.z);
                if (SceneCollision.isFreeAt(entity, floated)) {
                    candidate = floated;
                    adjustments.add(Adjustment.FLUID_BUOYANCY);
                }
            }
        }

        // 4. Cliff / ledge drop protection
        if (policy.preventCliffDrop() && !fluid.inFluid()) {
            VoxelShapeScanner.SurfaceSample below = VoxelShapeScanner.findSupportSurface(
                    level, candidate.x, candidate.y, candidate.z, 0.25, policy.maxAllowedDrop());
            if (!below.hasSupport()) {
                candidate = start;
                adjustments.add(Adjustment.CLIFF_CLAMPED);
            }
        }

        // 5. Soft push-out against non-participating nearby solid entities
        if (policy.entitySoftPushout() && policy.pushoutStrength() > 1.0e-4) {
            AABB queryBox = entity.getBoundingBox().move(candidate.subtract(entity.position())).inflate(0.2);
            List<Entity> others = level.getEntities(entity, queryBox,
                    other -> other.isAlive() && !other.isSpectator() && other.isPushable()
                            && (sceneParticipants == null || !sceneParticipants.contains(other)));
            if (!others.isEmpty()) {
                Vec3 push = Vec3.ZERO;
                for (Entity other : others) {
                    Vec3 away = new Vec3(candidate.x - other.getX(), 0.0, candidate.z - other.getZ());
                    double len = away.length();
                    if (len > 1.0e-4) {
                        push = push.add(away.scale(policy.pushoutStrength() / len * 0.25));
                    }
                }
                if (push.lengthSqr() > 1.0e-6) {
                    Vec3 pushed = SceneCollision.resolveSlide(entity, candidate, candidate.add(push));
                    if (pushed.distanceToSqr(candidate) > 1.0e-6) {
                        candidate = pushed;
                        adjustments.add(Adjustment.ENTITY_PUSHOUT);
                    }
                }
            }
        }

        boolean corrected = !adjustments.isEmpty() || candidate.distanceToSqr(desiredTo) > 1.0e-6;
        return new Result(candidate, corrected, adjustments);
    }

    /** Pure deterministic correction overload for unit testing without a live Minecraft world. */
    public static Result correctPure(Vec3 from, Vec3 desiredTo, double entityHeight,
                                     double supportTopY, double ceilingClearance,
                                     FluidEnvironmentSensor.FluidSample fluid, Policy policy) {
        if (policy == null || !policy.enabled()) return new Result(desiredTo, false, Set.of());
        Vec3 candidate = desiredTo;
        EnumSet<Adjustment> adjustments = EnumSet.noneOf(Adjustment.class);

        if (policy.stepUpSlabsAndStairs() && Double.isFinite(supportTopY)) {
            double dy = supportTopY - candidate.y;
            if (dy > 1.0e-4 && dy <= policy.maxStepUp() + 1.0e-4) {
                candidate = new Vec3(candidate.x, supportTopY, candidate.z);
                adjustments.add(Adjustment.VOXEL_STEP_UP);
            }
        }
        if (policy.enforceCeilingClearance() && ceilingClearance < entityHeight - 1.0e-3) {
            candidate = from;
            adjustments.add(Adjustment.CEILING_CLAMPED);
        }
        if (fluid != null) {
            if (policy.avoidHazardousFluids() && fluid.hazardous()) {
                candidate = from;
                adjustments.add(Adjustment.HAZARD_AVOIDED);
            } else if (policy.enableFluidBuoyancy() && fluid.kind() == FluidEnvironmentSensor.FluidKind.WATER) {
                double by = FluidEnvironmentSensor.computeBuoyantY(candidate.y, fluid, entityHeight, policy.preferredWaterImmersion());
                if (Math.abs(by - candidate.y) > 1.0e-4) {
                    candidate = new Vec3(candidate.x, by, candidate.z);
                    adjustments.add(Adjustment.FLUID_BUOYANCY);
                }
            }
        }
        if (policy.preventCliffDrop() && (fluid == null || !fluid.inFluid()) && !Double.isFinite(supportTopY)) {
            candidate = from;
            adjustments.add(Adjustment.CLIFF_CLAMPED);
        }
        return new Result(candidate, !adjustments.isEmpty(), adjustments);
    }
}
