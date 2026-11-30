package com.kltyton.interactiveanimation.scene.ik;

import net.minecraft.world.phys.Vec3;

/**
 * Virtual Two-Bone Limb IK for Minecraft humanoids (Vanilla, PAL + More Rotation, PlayerAnimator + bendy-lib).
 * Treats a 12px limb as two 6px segments (upper arm/thigh + forearm/shin) joined at the bend midpoint.
 * When bend support is active, emits shoulder rotation + exact elbow/knee bend angle;
 * on pure vanilla models without bend support, gracefully aims the rigid limb with optional clamped shoulder reach.
 */
public final class VirtualBendLimbSolver {
    /** Standard player arm/leg segment lengths in blocks (6 model pixels = 0.375 blocks each). */
    public static final double SEGMENT_LENGTH_BLOCKS = 6.0 / 16.0;
    private static final double PIXELS_PER_BLOCK = 16.0;

    public record Solution(Vec3 shoulderRotationDeg, Vec3 bendAngleDeg,
                           Vec3 vanillaShoulderShiftPx, Vec3 solvedHandLocalPos, boolean reached) {}

    private VirtualBendLimbSolver() {}

    /**
     * @param shoulderLocalPos shoulder pivot in entity-local Y-up space (+X left, +Y up, +Z forward)
     * @param targetLocalPos   desired hand/foot contact point in entity-local Y-up space
     * @param poleHintLocal    desired elbow/knee bend hint direction in entity-local space
     * @param entityScale      entity scale factor (1.0 for normal player)
     * @param hasBendChannel   whether PAL More Rotation / bendy-lib bend deformation is active
     */
    public static Solution solve(Vec3 shoulderLocalPos, Vec3 targetLocalPos, Vec3 poleHintLocal,
                                 double entityScale, boolean hasBendChannel,
                                 double softZoneRatio, double maxReachRatio,
                                 double minBendDeg, double maxBendDeg) {
        double segLen = SEGMENT_LENGTH_BLOCKS * Math.max(0.1, entityScale);
        TwoBoneIkSolver.Result ik = TwoBoneIkSolver.solve(
                shoulderLocalPos, segLen, segLen, targetLocalPos, poleHintLocal,
                softZoneRatio, maxReachRatio, minBendDeg, maxBendDeg);

        if (hasBendChannel) {
            Vec3 shoulderDeg = IkMath.limbDirectionToEulerDeg(ik.upperDir(), poleHintLocal);
            // Positive bend.x in PAL / bendy-lib flexes the forearm forward/inward opposite to the elbow pole.
            double bendDeg = Math.toDegrees(ik.elbowBendRad());
            Vec3 bendVec = new Vec3(bendDeg, 0.0, 0.0);
            boolean reached = ik.endPos().distanceTo(targetLocalPos) <= 0.08 * Math.max(1.0, entityScale);
            return new Solution(shoulderDeg, bendVec, Vec3.ZERO, ik.endPos(), reached);
        }

        // Pure Vanilla fallback (rigid 12px limb): aim directly toward target and allow tiny clamped reach shift (<= 2px)
        // so hands touch without detaching noticeably from shoulders.
        Vec3 toTarget = targetLocalPos.subtract(shoulderLocalPos);
        double dist = toTarget.length();
        Vec3 aimDir = IkMath.safeNormalize(toTarget, new Vec3(0.0, -1.0, 0.0));
        Vec3 shoulderDeg = IkMath.limbDirectionToEulerDeg(aimDir, null);
        double fullLimbLen = segLen * 2.0;
        double shiftBlocks = IkMath.clamp(dist - fullLimbLen, -0.06, 0.125 * entityScale);
        Vec3 shiftLocal = aimDir.scale(shiftBlocks);
        // Convert entity-local shift (+X left, +Y up, +Z forward) to ModelPart delta (+x, -y, -z) in pixels:
        Vec3 shiftPx = new Vec3(shiftLocal.x * PIXELS_PER_BLOCK, shiftLocal.y * PIXELS_PER_BLOCK, -shiftLocal.z * PIXELS_PER_BLOCK);
        Vec3 handPos = shoulderLocalPos.add(shiftLocal).add(aimDir.scale(fullLimbLen));
        boolean reached = handPos.distanceTo(targetLocalPos) <= 0.12 * Math.max(1.0, entityScale);
        return new Solution(shoulderDeg, Vec3.ZERO, shiftPx, handPos, reached);
    }

    /** Standard vanilla player shoulder/hip pivot in entity-local Y-up blocks (scaled by entityScale). */
    public static Vec3 humanoidPivotLocal(String boneName, double entityScale) {
        double s = Math.max(0.1, entityScale);
        return switch (boneName) {
            case "left_arm" -> new Vec3(5.0 / 16.0 * s, 22.0 / 16.0 * s, 0.0);
            case "right_arm" -> new Vec3(-5.0 / 16.0 * s, 22.0 / 16.0 * s, 0.0);
            case "left_leg" -> new Vec3(1.9 / 16.0 * s, 12.0 / 16.0 * s, 0.0);
            case "right_leg" -> new Vec3(-1.9 / 16.0 * s, 12.0 / 16.0 * s, 0.0);
            case "head" -> new Vec3(0.0, 24.0 / 16.0 * s, 0.0);
            case "body", "torso" -> new Vec3(0.0, 18.0 / 16.0 * s, 0.0);
            default -> new Vec3(0.0, 18.0 / 16.0 * s, 0.0);
        };
    }
}
