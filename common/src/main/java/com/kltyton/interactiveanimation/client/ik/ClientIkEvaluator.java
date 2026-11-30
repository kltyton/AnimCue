package com.kltyton.interactiveanimation.client.ik;

import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import com.kltyton.interactiveanimation.scene.ik.AimIkSolver;
import com.kltyton.interactiveanimation.scene.ik.FabrikSolver;
import com.kltyton.interactiveanimation.scene.ik.IkMath;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.kltyton.interactiveanimation.scene.ik.TwoBoneIkSolver;
import com.kltyton.interactiveanimation.scene.ik.VirtualBendLimbSolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Evaluates per-role IK constraints in entity-local space against live Dynamic Target Anchors. */
public final class ClientIkEvaluator {
    private static final double PIXELS_PER_BLOCK = 16.0;

    private ClientIkEvaluator() {}

    public static Map<String, SolvedBoneOverride> evaluate(Entity actorEntity, BoneTrack.Pose actorPose,
                                                           List<IkConstraint.Spec> constraints,
                                                           Function<String, TargetAnchor.Transform> anchorResolver,
                                                           double seconds, boolean hasBendChannel) {
        return evaluate(actorEntity, actorPose, constraints, anchorResolver, seconds, hasBendChannel, null);
    }

    public static Map<String, SolvedBoneOverride> evaluate(Entity actorEntity, BoneTrack.Pose actorPose,
                                                           List<IkConstraint.Spec> constraints,
                                                           Function<String, TargetAnchor.Transform> anchorResolver,
                                                           double seconds, boolean hasBendChannel,
                                                           MolangContext molangContext) {
        if (constraints == null || constraints.isEmpty() || actorPose == null || anchorResolver == null) {
            return Map.of();
        }
        double scale = actorEntity == null ? 1.0 : EntityMetricsCompat.entityScale(actorEntity);
        float actorYaw = (float) actorPose.rotation().y;
        Vec3 actorOrigin = actorPose.position();
        var overrides = new LinkedHashMap<String, SolvedBoneOverride>();

        for (IkConstraint.Spec spec : constraints) {
            double rawWeight = molangContext == null
                    ? spec.weight().sampleClamped01(seconds)
                    : spec.weight().sampleClamped01(seconds, molangContext);
            if (rawWeight <= 1e-4) continue;
            float weight = (float) rawWeight;

            TargetAnchor.Transform anchor = anchorResolver.apply(spec.targetAnchor());
            if (anchor == null) continue;

            Vec3 worldTarget = anchor.position();
            if (spec.effectorOffset() != null && spec.effectorOffset().lengthSqr() > 1e-10) {
                worldTarget = worldTarget.add(spec.effectorOffset().scale(1.0 / PIXELS_PER_BLOCK));
            }
            Vec3 localTarget = worldToActorLocal(worldTarget, actorOrigin, actorYaw);

            switch (spec.type()) {
                case AIM -> evaluateAim(spec, localTarget, scale, weight, overrides);
                case TWO_BONE -> evaluateTwoBone(spec, actorEntity, actorOrigin, actorYaw, localTarget,
                        scale, hasBendChannel, weight, overrides);
                case FABRIK -> evaluateFabrik(spec, actorEntity, actorOrigin, actorYaw, localTarget,
                        scale, weight, overrides);
            }
        }
        return overrides.isEmpty() ? Map.of() : Map.copyOf(overrides);
    }

    private static void evaluateAim(IkConstraint.Spec spec, Vec3 localTarget, double scale, float weight,
                                    Map<String, SolvedBoneOverride> out) {
        String rootBone = spec.chain().get(0);
        Vec3 originLocal = VirtualBendLimbSolver.humanoidPivotLocal(rootBone, scale);
        List<AimIkSolver.BoneAim> aims = AimIkSolver.solve(spec.chain(), spec.chainWeights(),
                originLocal, localTarget, spec.maxYawDeg(), spec.maxPitchDeg());
        for (AimIkSolver.BoneAim aim : aims) {
            out.put(aim.bone(), SolvedBoneOverride.additiveAim(aim.rotationDeltaDeg(), weight));
        }
    }

    private static void evaluateTwoBone(IkConstraint.Spec spec, Entity actorEntity, Vec3 actorOrigin, float actorYaw,
                                        Vec3 localTarget, double scale, boolean hasBendChannel, float weight,
                                        Map<String, SolvedBoneOverride> out) {
        if (spec.chain().size() == 1) {
            String bone = spec.chain().get(0);
            Vec3 shoulderLocal = queryLocalPivot(actorEntity, bone, actorOrigin, actorYaw,
                    VirtualBendLimbSolver.humanoidPivotLocal(bone, scale));
            var sol = VirtualBendLimbSolver.solve(
                    shoulderLocal, localTarget, spec.poleHint(), scale, hasBendChannel,
                    spec.softZoneRatio(), spec.maxReachRatio(), spec.minAngleDeg(), spec.maxAngleDeg());
            out.put(bone, SolvedBoneOverride.absoluteLimb(
                    sol.shoulderRotationDeg(), sol.bendAngleDeg(), sol.vanillaShoulderShiftPx(),
                    hasBendChannel, !hasBendChannel && sol.vanillaShoulderShiftPx().lengthSqr() > 1e-6, weight));
            return;
        }

        // Explicit 2-bone hierarchical chain (GeckoLib / SBM / KBR models: e.g. upper_arm -> forearm [-> hand]).
        String upperBone = spec.chain().get(0);
        String lowerBone = spec.chain().get(1);
        double defaultSeg = VirtualBendLimbSolver.SEGMENT_LENGTH_BLOCKS * scale;
        Vec3 rootLocal = queryLocalPivot(actorEntity, upperBone, actorOrigin, actorYaw,
                VirtualBendLimbSolver.humanoidPivotLocal(upperBone, scale));
        Vec3 midLocal = queryLocalPivot(actorEntity, lowerBone, actorOrigin, actorYaw,
                rootLocal.add(0.0, -defaultSeg, 0.0));
        double l1 = Math.max(0.05, midLocal.distanceTo(rootLocal));
        double l2 = defaultSeg;
        if (spec.chain().size() >= 3) {
            Vec3 endLocal = queryLocalPivot(actorEntity, spec.chain().get(2), actorOrigin, actorYaw,
                    midLocal.add(0.0, -defaultSeg, 0.0));
            l2 = Math.max(0.05, endLocal.distanceTo(midLocal));
        }

        TwoBoneIkSolver.Result res = TwoBoneIkSolver.solve(
                rootLocal, l1, l2, localTarget, spec.poleHint(),
                spec.softZoneRatio(), spec.maxReachRatio(), spec.minAngleDeg(), spec.maxAngleDeg());
        Vec3 upperRot = IkMath.limbDirectionToEulerDeg(res.upperDir(), spec.poleHint());
        Vec3 lowerLocalRot = new Vec3(-Math.toDegrees(res.elbowBendRad()), 0.0, 0.0);
        out.put(upperBone, SolvedBoneOverride.absoluteLimb(upperRot, Vec3.ZERO, Vec3.ZERO, false, false, weight));
        out.put(lowerBone, SolvedBoneOverride.absoluteLimb(lowerLocalRot, Vec3.ZERO, Vec3.ZERO, false, false, weight));
    }

    private static void evaluateFabrik(IkConstraint.Spec spec, Entity actorEntity, Vec3 actorOrigin, float actorYaw,
                                       Vec3 localTarget, double scale, float weight,
                                       Map<String, SolvedBoneOverride> out) {
        int count = spec.chain().size();
        double seg = VirtualBendLimbSolver.SEGMENT_LENGTH_BLOCKS * scale;
        var joints = new ArrayList<Vec3>(count + 1);
        Vec3 cursor = queryLocalPivot(actorEntity, spec.chain().get(0), actorOrigin, actorYaw,
                VirtualBendLimbSolver.humanoidPivotLocal(spec.chain().get(0), scale));
        joints.add(cursor);
        for (int i = 1; i < count; i++) {
            Vec3 fallback = cursor.add(0.0, -seg, 0.0);
            cursor = queryLocalPivot(actorEntity, spec.chain().get(i), actorOrigin, actorYaw, fallback);
            joints.add(cursor);
        }
        // Synthetic end effector tip extending past the last bone in chain.
        joints.add(cursor.add(0.0, -seg, 0.0));

        FabrikSolver.Result res = FabrikSolver.solve(joints, localTarget, spec.poleHint(),
                spec.maxIterations(), spec.softZoneRatio(), spec.maxReachRatio());
        List<Vec3> solved = res.jointPositions();
        for (int i = 0; i < count; i++) {
            Vec3 dir = IkMath.safeNormalize(solved.get(i + 1).subtract(solved.get(i)), new Vec3(0.0, -1.0, 0.0));
            Vec3 euler = IkMath.limbDirectionToEulerDeg(dir, spec.poleHint());
            out.put(spec.chain().get(i), SolvedBoneOverride.absoluteLimb(euler, Vec3.ZERO, Vec3.ZERO, false, false, weight));
        }
    }

    private static Vec3 queryLocalPivot(Entity actorEntity, String boneName, Vec3 actorOrigin, float actorYaw, Vec3 fallback) {
        if (actorEntity != null) {
            BoneTransformCache.LiveBone live = BoneTransformCache.query(actorEntity.getId(), boneName);
            if (live != null) {
                return worldToActorLocal(live.worldPosition(), actorOrigin, actorYaw);
            }
        }
        return fallback;
    }

    /** Exact inverse of {@link com.kltyton.interactiveanimation.api.SceneSubject.Frame#offset(Vec3)}. */
    public static Vec3 worldToActorLocal(Vec3 worldPos, Vec3 actorOrigin, float actorYaw) {
        return worldPos.subtract(actorOrigin).yRot((float) Math.toRadians(actorYaw));
    }
}
