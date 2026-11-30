package com.kltyton.interactiveanimation.scene.ik;

import net.minecraft.world.phys.Vec3;

/** Solved per-bone IK override produced by {@link com.kltyton.interactiveanimation.client.ik.ClientIkEvaluator}. */
public record SolvedBoneOverride(Vec3 positionDeltaPx, Vec3 rotationDeg, Vec3 bendDeg,
                                 boolean hasPosition, boolean hasRotation, boolean hasBend,
                                 boolean additiveRotation, float weight) {
    public SolvedBoneOverride {
        positionDeltaPx = positionDeltaPx == null ? Vec3.ZERO : positionDeltaPx;
        rotationDeg = rotationDeg == null ? Vec3.ZERO : rotationDeg;
        bendDeg = bendDeg == null ? Vec3.ZERO : bendDeg;
        weight = Math.max(0.0F, Math.min(1.0F, weight));
    }

    public static SolvedBoneOverride absoluteLimb(Vec3 rotationDeg, Vec3 bendDeg, Vec3 shiftPx,
                                                  boolean hasBend, boolean hasShift, float weight) {
        return new SolvedBoneOverride(shiftPx, rotationDeg, bendDeg, hasShift, true, hasBend, false, weight);
    }

    public static SolvedBoneOverride additiveAim(Vec3 rotationDeltaDeg, float weight) {
        return new SolvedBoneOverride(Vec3.ZERO, rotationDeltaDeg, Vec3.ZERO, false, true, false, true, weight);
    }
}
