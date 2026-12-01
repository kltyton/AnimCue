package com.kltyton.interactiveanimation.client.render;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * Immutable, render-thread-safe extracted animation state for one entity (A08/A09).
 * Separates animation sampling & layer composition (extracted on the client tick / state extraction phase)
 * from actual model/GPU rendering, making concurrent or multi-threaded render pipelines race-free.
 */
public record RenderPoseSnapshot(int entityId, UUID primarySessionId, String primaryRole,
                                 boolean physical, BoneTrack.Pose rootPose,
                                 float rootBlendWeight, float boneBlendWeight,
                                 Map<String, BoneTrack.Pose> bonePoses,
                                 Map<String, Vec3> boneBendsDeg,
                                 Map<String, SolvedBoneOverride> ikOverrides,
                                 long frameRevision) {
    public RenderPoseSnapshot {
        bonePoses = Map.copyOf(bonePoses == null ? Map.of() : bonePoses);
        boneBendsDeg = Map.copyOf(boneBendsDeg == null ? Map.of() : boneBendsDeg);
        ikOverrides = Map.copyOf(ikOverrides == null ? Map.of() : ikOverrides);
    }

    public boolean hasActivePose() {
        return (!bonePoses.isEmpty() || !ikOverrides.isEmpty()) && boneBlendWeight > 1.0e-4F;
    }

    public BoneTrack.Pose bone(String name) {
        return bonePoses.get(name);
    }

    public Vec3 bendDeg(String name) {
        return boneBendsDeg.getOrDefault(name, Vec3.ZERO);
    }

    public SolvedBoneOverride ikOverride(String name) {
        SolvedBoneOverride direct = ikOverrides.get(name);
        if (direct != null) return direct;
        if ("torso".equals(name)) return ikOverrides.get("body");
        if ("body".equals(name)) return ikOverrides.get("torso");
        return null;
    }
}
