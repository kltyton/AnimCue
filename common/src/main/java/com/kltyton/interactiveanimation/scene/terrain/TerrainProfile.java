package com.kltyton.interactiveanimation.scene.terrain;

import net.minecraft.world.phys.Vec3;

/**
 * Snapshot of 3D terrain and environmental obstacles around an actor or target.
 * Shared by dynamic scene matching, motion warping slope/ground alignment, and safe recovery.
 */
public record TerrainProfile(double groundY, boolean hasGround, Vec3 slopeNormal, double slopeAngleDeg,
                             double frontWallDistance, double backWallDistance, double ledgeDropAhead,
                             double ceilingClearance, boolean inWater, boolean inAir, boolean hazardous) {
    public static final TerrainProfile FLAT_OPEN = new TerrainProfile(
            0.0, true, new Vec3(0.0, 1.0, 0.0), 0.0,
            Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0,
            Double.POSITIVE_INFINITY, false, false, false);

    public TerrainProfile {
        slopeNormal = slopeNormal == null || slopeNormal.lengthSqr() < 1e-8
                ? new Vec3(0.0, 1.0, 0.0) : slopeNormal.normalize();
    }

    public boolean wallAhead(double thresholdBlocks) {
        return frontWallDistance <= thresholdBlocks;
    }

    public boolean wallBehind(double thresholdBlocks) {
        return backWallDistance <= thresholdBlocks;
    }

    public boolean ledgeAhead(double dropThresholdBlocks) {
        return ledgeDropAhead >= dropThresholdBlocks;
    }

    public boolean hasCeilingClearance(double requiredHeight) {
        return ceilingClearance >= requiredHeight;
    }
}
