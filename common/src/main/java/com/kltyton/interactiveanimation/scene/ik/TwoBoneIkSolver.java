package com.kltyton.interactiveanimation.scene.ik;

import net.minecraft.world.phys.Vec3;

/**
 * Analytic Two-Bone IK solver using the Law of Cosines with pole-vector plane control
 * and soft asymptotic reach clamping (eliminating elbow/knee pop at full extension).
 */
public final class TwoBoneIkSolver {
    public record Result(Vec3 rootPos, Vec3 midPos, Vec3 endPos,
                         Vec3 upperDir, Vec3 lowerDir,
                         double elbowBendRad, double effectiveDistance, boolean fullyExtended) {}

    private TwoBoneIkSolver() {}

    public static Result solve(Vec3 rootPos, double upperLen, double lowerLen,
                               Vec3 targetPos, Vec3 poleHint,
                               double softZoneRatio, double maxReachRatio,
                               double minBendDeg, double maxBendDeg) {
        double l1 = Math.max(IkMath.EPSILON, upperLen);
        double l2 = Math.max(IkMath.EPSILON, lowerLen);
        double maxLen = l1 + l2;
        double minLen = Math.abs(l1 - l2) + 1e-4;

        Vec3 toTarget = targetPos.subtract(rootPos);
        double rawDist = toTarget.length();
        Vec3 dirToTarget = IkMath.safeNormalize(toTarget, new Vec3(0.0, -1.0, 0.0));

        double clampedDist = IkMath.softClampDistance(rawDist, maxLen, softZoneRatio, maxReachRatio);
        clampedDist = Math.max(minLen, clampedDist);

        // Enforce bend-angle limits (minBendDeg <= interior deflection <= maxBendDeg):
        // Bend angle = PI - interior angle at elbow B (0 = straight arm, 90 deg = right angle).
        double minBendRad = Math.toRadians(IkMath.clamp(minBendDeg, 0.0, 179.0));
        double maxBendRad = Math.toRadians(IkMath.clamp(maxBendDeg, minBendDeg, 179.0));
        double maxDistByMinBend = Math.sqrt(l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(minBendRad));
        double minDistByMaxBend = Math.sqrt(Math.max(1e-8, l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(maxBendRad)));
        double dist = IkMath.clamp(clampedDist, Math.max(minLen, minDistByMaxBend), Math.min(maxLen * maxReachRatio, maxDistByMinBend));

        // Law of cosines at root joint A: angle alpha between dirToTarget and upper segment AB.
        double cosAlpha = IkMath.clamp((l1 * l1 + dist * dist - l2 * l2) / (2.0 * l1 * dist), -1.0, 1.0);
        double sinAlpha = Math.sqrt(Math.max(0.0, 1.0 - cosAlpha * cosAlpha));

        // Pole axis perpendicular to dirToTarget: elbow bends toward poleDir!
        Vec3 poleAxis = IkMath.perpendicularUnit(poleHint, dirToTarget, new Vec3(0.0, 0.0, -1.0));
        Vec3 upperDir = dirToTarget.scale(cosAlpha).add(poleAxis.scale(sinAlpha)).normalize();
        Vec3 midPos = rootPos.add(upperDir.scale(l1));
        Vec3 endPos = rootPos.add(dirToTarget.scale(dist));
        Vec3 lowerDir = IkMath.safeNormalize(endPos.subtract(midPos), upperDir);

        double bendRad = Math.acos(IkMath.clamp(upperDir.dot(lowerDir), -1.0, 1.0));
        boolean fullExt = rawDist >= maxLen * softZoneRatio;
        return new Result(rootPos, midPos, endPos, upperDir, lowerDir, bendRad, dist, fullExt);
    }
}
