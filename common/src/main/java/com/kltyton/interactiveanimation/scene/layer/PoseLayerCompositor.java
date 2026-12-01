package com.kltyton.interactiveanimation.scene.layer;

import com.kltyton.interactiveanimation.api.BoneMask;
import com.kltyton.interactiveanimation.api.SceneLayer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

/**
 * Deterministic multi-layer pose compositor (A16).
 *
 * <p>Combines multiple concurrently active scene layers targeting the same entity in ascending
 * {@code layerOrder}, respecting each layer's {@link BoneMask}, {@link SceneLayer.BlendMode}
 * ({@code OVERRIDE}, {@code MASKED_BLEND}, {@code ADDITIVE}), weight, bend channels, and IK overrides.</p>
 */
public final class PoseLayerCompositor {
    private PoseLayerCompositor() {}

    /** Evaluated single-layer sample for one entity at the current frame. */
    public record LayerSample(SceneLayer.Config config,
                              BoneTrack.Pose rootPose,
                              float rootWeight,
                              float boneWeight,
                              Map<String, BoneTrack.Pose> bones,
                              Map<String, Vec3> bends,
                              Map<String, SolvedBoneOverride> ikOverrides) {
        public LayerSample {
            config = config == null ? SceneLayer.Config.BASE : config;
            bones = bones == null ? Map.of() : bones;
            bends = bends == null ? Map.of() : bends;
            ikOverrides = ikOverrides == null ? Map.of() : ikOverrides;
        }
    }

    /** Final composed pose across all active layers. */
    public record ComposedPose(BoneTrack.Pose rootPose,
                               float rootWeight,
                               float boneWeight,
                               Map<String, BoneTrack.Pose> bones,
                               Map<String, Vec3> bends,
                               Map<String, SolvedBoneOverride> ikOverrides) {}

    /**
     * Composes {@code layers} in ascending {@code layerOrder}.
     * Returns {@code null} if {@code layers} is null or empty.
     */
    public static ComposedPose compose(List<LayerSample> layers) {
        if (layers == null || layers.isEmpty()) return null;
        if (layers.size() == 1) {
            LayerSample only = layers.get(0);
            BoneMask mask = only.config().mask();
            Map<String, BoneTrack.Pose> filteredBones = new LinkedHashMap<>();
            only.bones().forEach((name, pose) -> {
                if (mask.includesBone(name)) filteredBones.put(name, pose);
            });
            Map<String, Vec3> filteredBends = new LinkedHashMap<>();
            only.bends().forEach((name, bend) -> {
                if (mask.includesBone(name)) filteredBends.put(name, bend);
            });
            Map<String, SolvedBoneOverride> filteredIk = new LinkedHashMap<>();
            only.ikOverrides().forEach((name, ik) -> {
                if (mask.includesBone(name)) filteredIk.put(name, ik);
            });
            float w = clamp01(only.config().weight());
            return new ComposedPose(only.rootPose(),
                    mask.controlsRootMotion() ? only.rootWeight() * w : 0.0F,
                    only.boneWeight() * w,
                    filteredBones, filteredBends, filteredIk);
        }

        List<LayerSample> ordered = new ArrayList<>(layers);
        ordered.sort(Comparator.comparingInt(l -> l.config().layerOrder()));

        BoneTrack.Pose accRoot = null;
        float accRootWeight = 0.0F;
        float accBoneWeight = 0.0F;
        Map<String, BoneTrack.Pose> accBones = new LinkedHashMap<>();
        Map<String, Vec3> accBends = new LinkedHashMap<>();
        Map<String, SolvedBoneOverride> accIk = new LinkedHashMap<>();

        for (LayerSample layer : ordered) {
            SceneLayer.Config cfg = layer.config();
            BoneMask mask = cfg.mask();
            float layerWeight = clamp01(cfg.weight());
            float effBoneW = clamp01(layer.boneWeight() * layerWeight);
            float effRootW = clamp01(layer.rootWeight() * layerWeight);
            if (effBoneW <= 1e-4F && effRootW <= 1e-4F) continue;

            // 1. Root pose composition
            if (layer.rootPose() != null && effRootW > 1e-4F) {
                if (cfg.mode() == SceneLayer.BlendMode.ADDITIVE && cfg.additiveRoot()) {
                    if (accRoot == null) {
                        accRoot = scalePose(layer.rootPose(), effRootW);
                        accRootWeight = effRootW;
                    } else {
                        accRoot = addPose(accRoot, layer.rootPose(), effRootW);
                    }
                } else if (mask.controlsRootMotion()) {
                    if (accRoot == null || cfg.mode() == SceneLayer.BlendMode.OVERRIDE) {
                        accRoot = accRoot == null ? layer.rootPose() : accRoot.lerp(layer.rootPose(), effRootW);
                    } else {
                        accRoot = accRoot.lerp(layer.rootPose(), effRootW);
                    }
                    accRootWeight = Math.max(accRootWeight, effRootW);
                }
            }

            // 2. Bone poses
            Set<String> candidateBones = new LinkedHashSet<>(layer.bones().keySet());
            for (String bone : candidateBones) {
                if (!mask.includesBone(bone)) continue;
                BoneTrack.Pose incoming = layer.bones().get(bone);
                if (incoming == null) continue;
                BoneTrack.Pose base = accBones.get(bone);
                BoneTrack.Pose merged = switch (cfg.mode()) {
                    case OVERRIDE -> base == null || effBoneW >= 0.9999F ? incoming : base.lerp(incoming, effBoneW);
                    case MASKED_BLEND -> base == null ? scalePoseFromNeutral(incoming, effBoneW) : base.lerp(incoming, effBoneW);
                    case ADDITIVE -> base == null ? scalePoseFromNeutral(incoming, effBoneW) : addPose(base, incoming, effBoneW);
                };
                accBones.put(bone, merged);
                accBoneWeight = Math.max(accBoneWeight, effBoneW);
            }

            // 3. Bend channels
            for (var entry : layer.bends().entrySet()) {
                String bone = entry.getKey();
                if (!mask.includesBone(bone)) continue;
                Vec3 incoming = entry.getValue();
                if (incoming == null) continue;
                Vec3 base = accBends.getOrDefault(bone, Vec3.ZERO);
                Vec3 merged = switch (cfg.mode()) {
                    case OVERRIDE -> effBoneW >= 0.9999F ? incoming : base.lerp(incoming, effBoneW);
                    case MASKED_BLEND -> base.lerp(incoming, effBoneW);
                    case ADDITIVE -> base.add(incoming.scale(effBoneW));
                };
                accBends.put(bone, merged);
            }

            // 4. IK overrides
            for (var entry : layer.ikOverrides().entrySet()) {
                String bone = entry.getKey();
                if (!mask.includesBone(bone)) continue;
                SolvedBoneOverride incoming = entry.getValue();
                if (incoming == null || incoming.weight() <= 1e-4F) continue;
                float scaledW = clamp01(incoming.weight() * layerWeight);
                SolvedBoneOverride existing = accIk.get(bone);
                if (existing == null || cfg.mode() == SceneLayer.BlendMode.OVERRIDE) {
                    accIk.put(bone, new SolvedBoneOverride(
                            incoming.positionDeltaPx(), incoming.rotationDeg(), incoming.bendDeg(),
                            incoming.hasPosition(), incoming.hasRotation(), incoming.hasBend(),
                            incoming.additiveRotation(), scaledW));
                } else {
                    accIk.put(bone, new SolvedBoneOverride(
                            existing.positionDeltaPx().add(incoming.positionDeltaPx().scale(scaledW)),
                            existing.rotationDeg().add(incoming.rotationDeg().scale(scaledW)),
                            existing.bendDeg().add(incoming.bendDeg().scale(scaledW)),
                            existing.hasPosition() || incoming.hasPosition(),
                            existing.hasRotation() || incoming.hasRotation(),
                            existing.hasBend() || incoming.hasBend(),
                            existing.additiveRotation() && incoming.additiveRotation(),
                            Math.max(existing.weight(), scaledW)));
                }
            }
        }

        if (accRoot == null) {
            accRoot = ordered.get(0).rootPose();
        }
        return new ComposedPose(accRoot, accRootWeight, accBoneWeight, accBones, accBends, accIk);
    }

    private static BoneTrack.Pose addPose(BoneTrack.Pose base, BoneTrack.Pose delta, float weight) {
        Vec3 pos = base.position().add(delta.position().scale(weight));
        Vec3 rot = base.rotation().add(delta.rotation().scale(weight));
        Vec3 scale = new Vec3(
                base.scale().x * BlendEvaluator.lerp(1.0F, (float) delta.scale().x, weight),
                base.scale().y * BlendEvaluator.lerp(1.0F, (float) delta.scale().y, weight),
                base.scale().z * BlendEvaluator.lerp(1.0F, (float) delta.scale().z, weight));
        return new BoneTrack.Pose(pos, rot, scale);
    }

    private static BoneTrack.Pose scalePoseFromNeutral(BoneTrack.Pose pose, float weight) {
        return new BoneTrack.Pose(
                pose.position().scale(weight),
                pose.rotation().scale(weight),
                new Vec3(
                        BlendEvaluator.lerp(1.0F, (float) pose.scale().x, weight),
                        BlendEvaluator.lerp(1.0F, (float) pose.scale().y, weight),
                        BlendEvaluator.lerp(1.0F, (float) pose.scale().z, weight)));
    }

    private static BoneTrack.Pose scalePose(BoneTrack.Pose pose, float weight) {
        return scalePoseFromNeutral(pose, weight);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) return 0.0F;
        return Math.max(0.0F, Math.min(1.0F, v));
    }
}
