package com.kltyton.interactiveanimation.scene.blend;

import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** Immutable snapshot of sampled bone and root poses used for crossfade & post-release blend-out. */
public record PoseSnapshot(BoneTrack.Pose root, Map<String, BoneTrack.Pose> bones,
                           Map<String, Vec3> bends) {
    public static final PoseSnapshot EMPTY = new PoseSnapshot(BoneTrack.IDENTITY, Map.of(), Map.of());

    public PoseSnapshot {
        root = root == null ? BoneTrack.IDENTITY : root;
        bones = Map.copyOf(bones == null ? Map.of() : bones);
        bends = Map.copyOf(bends == null ? Map.of() : bends);
    }

    public static PoseSnapshot capture(BoneTrack.Pose root, Map<String, BoneTrack> tracks, double seconds) {
        if (tracks == null || tracks.isEmpty()) return new PoseSnapshot(root, Map.of(), Map.of());
        var sampledBones = new java.util.LinkedHashMap<String, BoneTrack.Pose>(tracks.size());
        var sampledBends = new java.util.LinkedHashMap<String, Vec3>();
        tracks.forEach((name, track) -> {
            sampledBones.put(name, track.sample(seconds));
            if (track.hasBend()) sampledBends.put(name, track.bend().sample(seconds));
        });
        return new PoseSnapshot(root, sampledBones, sampledBends);
    }
}
