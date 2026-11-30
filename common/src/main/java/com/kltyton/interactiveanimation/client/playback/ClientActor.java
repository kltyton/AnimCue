package com.kltyton.interactiveanimation.client.playback;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Render data for one participant at a sampled instant, including blend weights and solved IK overrides. */
public record ClientActor(String role, Object visual, Entity bound, boolean physical, BoneTrack.Pose pose,
                          double seconds, Map<String, BoneTrack> bones, Set<String> missing,
                          BlendEvaluator.Weights blend, Map<String, SolvedBoneOverride> ikOverrides) {
    private static final Logger LOGGER = LogUtils.getLogger();

    public ClientActor(String role, Object visual, Entity bound, boolean physical, BoneTrack.Pose pose,
                       double seconds, Map<String, BoneTrack> bones, Set<String> missing) {
        this(role, visual, bound, physical, pose, seconds, bones, missing, BlendEvaluator.Weights.FULL, Map.of());
    }

    public ClientActor {
        blend = blend == null ? BlendEvaluator.Weights.FULL : blend;
        ikOverrides = ikOverrides == null ? Map.of() : Map.copyOf(ikOverrides);
    }

    public float boneBlendWeight() {
        return blend.bones();
    }

    public float rootBlendWeight() {
        return blend.root();
    }

    public boolean hasActivePose() {
        return (!bones.isEmpty() || !ikOverrides.isEmpty()) && blend.bones() > 1e-4F;
    }

    public boolean affectsBone(String name) {
        return bones.containsKey(name) || ikOverrides.containsKey(name);
    }

    public SolvedBoneOverride ikOverride(String name) {
        SolvedBoneOverride direct = ikOverrides.get(name);
        if (direct != null) return direct;
        if ("torso".equals(name)) return ikOverrides.get("body");
        if ("body".equals(name)) return ikOverrides.get("torso");
        return null;
    }

    /** Samples a bone track with optional branch crossfade from the outgoing snapshot. */
    public BoneTrack.Pose sampleBone(String name, BoneTrack track) {
        BoneTrack.Pose incoming = track.sample(seconds);
        if (!blend.isCrossfading()) return incoming;
        BoneTrack.Pose outgoing = blend.outgoing().bones().get(name);
        if (outgoing == null) return incoming;
        return BlendEvaluator.crossfadePose(outgoing, incoming, blend.crossfadeProgress());
    }

    /** Samples a bone bend channel (in degrees) with optional branch crossfade. */
    public Vec3 sampleBend(String name, BoneTrack track) {
        Vec3 incoming = track != null && track.hasBend() ? track.bend().sample(seconds) : Vec3.ZERO;
        if (!blend.isCrossfading()) return incoming;
        Vec3 outgoing = blend.outgoing().bends().get(name);
        if (outgoing == null) return incoming;
        return outgoing.lerp(incoming, blend.crossfadeProgress());
    }

    public void missingBone(String bone) {
        if (missing.add(bone)) LOGGER.warn("Scene role {} has no compatible bone {}", role, bone);
    }

    static Set<String> diagnostics() {
        return new HashSet<>();
    }
}
