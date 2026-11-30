package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonObject;
import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import java.util.List;
import java.util.Map;

public record SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                              List<Participant> participants, List<Marker> markers,
                              List<SoundKeyframe> sounds, List<ParticleKeyframe> particles,
                              BoneTrack camera,
                              Map<String, TargetAnchor.Spec> anchors,
                              List<SceneBranch.Rule> branches,
                              SceneBlend.Config blend) {
    public SceneDefinition {
        primaryAnimation = primaryAnimation.deepCopy();
        participants = List.copyOf(participants);
        markers = List.copyOf(markers);
        sounds = List.copyOf(sounds);
        particles = List.copyOf(particles);
        anchors = Map.copyOf(anchors == null ? Map.of() : anchors);
        branches = List.copyOf(branches == null ? List.of() : branches);
        blend = blend == null ? SceneBlend.Config.NONE : blend;
    }

    public SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                           List<Participant> participants, List<Marker> markers, BoneTrack camera) {
        this(id, length, primaryAnimation, participants, markers, List.of(), List.of(), camera,
                Map.of(), List.of(), SceneBlend.Config.NONE);
    }

    public SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                           List<Participant> participants, List<Marker> markers,
                           List<SoundKeyframe> sounds, List<ParticleKeyframe> particles,
                           BoneTrack camera) {
        this(id, length, primaryAnimation, participants, markers, sounds, particles, camera,
                Map.of(), List.of(), SceneBlend.Config.NONE);
    }

    @Override
    public JsonObject primaryAnimation() {
        return primaryAnimation.deepCopy();
    }

    public enum AssetKind { MODEL, ENTITY, BLOCK, ITEM }

    public record Participant(String role, AssetKind kind, String asset, BoneTrack root,
                              Map<String, BoneTrack> bones,
                              List<MotionWarp.Window> motionWarping,
                              List<IkConstraint.Spec> ikConstraints) {
        public Participant {
            bones = Map.copyOf(bones);
            motionWarping = List.copyOf(motionWarping == null ? List.of() : motionWarping);
            ikConstraints = List.copyOf(ikConstraints == null ? List.of() : ikConstraints);
        }

        public Participant(String role, AssetKind kind, String asset, BoneTrack root, Map<String, BoneTrack> bones) {
            this(role, kind, asset, root, bones, List.of(), List.of());
        }
    }

    public record Marker(double seconds, String instruction) {}

    public record SoundKeyframe(double seconds, String role, String effect, String locator) {}

    public record ParticleKeyframe(double seconds, String role, String effect, String locator, String script) {}
}
