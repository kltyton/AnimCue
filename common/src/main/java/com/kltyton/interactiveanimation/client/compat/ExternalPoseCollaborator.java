package com.kltyton.interactiveanimation.client.compat;

import com.kltyton.interactiveanimation.api.compat.ExternalPoseBridgeRegistry;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Helper used by AnimCue client renderers and bridges to collaborate with optional external
 * final poses (KBR Lite, PAL More Rotation, etc.) registered through
 * {@link ExternalPoseBridgeRegistry} (A22).
 */
public final class ExternalPoseCollaborator {
    private ExternalPoseCollaborator() {}

    /**
     * Samples the highest-priority external pose for {@code entity}, or {@code null} if no
     * external pose provider is active for this entity.
     */
    public static ExternalPoseBridgeRegistry.ExternalPose sample(Entity entity, float partialTick) {
        return ExternalPoseBridgeRegistry.sampleFirst(entity, partialTick);
    }

    /**
     * Collaboratively merges an external bone pose with an AnimCue bone pose using AnimCue's
     * active {@code animCueWeight} in {@code [0, 1]}.
     *
     * <p>When {@code animCueWeight == 1.0}, AnimCue's pose wins; when {@code 0 < animCueWeight < 1}
     * (e.g., during fade-in/fade-out or partial masked layers), smoothly interpolates from the
     * external runtime's final pose into AnimCue's pose instead of snapping to vanilla rest pose.</p>
     */
    public static BoneTrack.Pose blendWithExternal(BoneTrack.Pose externalPose, BoneTrack.Pose animCuePose,
                                                   float animCueWeight) {
        if (externalPose == null) return animCuePose;
        if (animCuePose == null) return externalPose;
        float w = Math.max(0.0F, Math.min(1.0F, animCueWeight));
        if (w <= 1e-4F) return externalPose;
        if (w >= 0.9999F) return animCuePose;
        return externalPose.lerp(animCuePose, w);
    }

    /** Collaboratively merges an external bend vector (degrees) with an AnimCue bend vector. */
    public static Vec3 blendBendWithExternal(Vec3 externalBend, Vec3 animCueBend, float animCueWeight) {
        if (externalBend == null) return animCueBend == null ? Vec3.ZERO : animCueBend;
        if (animCueBend == null) return externalBend;
        float w = Math.max(0.0F, Math.min(1.0F, animCueWeight));
        if (w <= 1e-4F) return externalBend;
        if (w >= 0.9999F) return animCueBend;
        return externalBend.lerp(animCueBend, w);
    }
}
