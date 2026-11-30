package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonObject;
import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneMatcher;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import java.util.List;
import java.util.Map;

public record SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                              List<Participant> participants, List<Marker> markers,
                              List<SoundKeyframe> sounds, List<ParticleKeyframe> particles,
                              BoneTrack camera,
                              Map<String, TargetAnchor.Spec> anchors,
                              List<SceneBranch.Rule> branches,
                              SceneBlend.Config blend,
                              SceneMatcher.Criteria matchCriteria,
                              int matchPriority,
                              double matchWeight,
                              SceneStateMachine.Definition stateMachine,
                              Map<String, SceneSocket.Spec> sockets,
                              List<PropBlueprint> props) {
    public SceneDefinition {
        primaryAnimation = primaryAnimation.deepCopy();
        participants = List.copyOf(participants);
        markers = List.copyOf(markers);
        sounds = List.copyOf(sounds);
        particles = List.copyOf(particles);
        anchors = Map.copyOf(anchors == null ? Map.of() : anchors);
        branches = List.copyOf(branches == null ? List.of() : branches);
        blend = blend == null ? SceneBlend.Config.NONE : blend;
        if (!Double.isFinite(matchWeight) || matchWeight <= 0.0) matchWeight = 1.0;
        sockets = Map.copyOf(sockets == null ? Map.of() : sockets);
        props = List.copyOf(props == null ? List.of() : props);
    }

    public SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                           List<Participant> participants, List<Marker> markers, BoneTrack camera) {
        this(id, length, primaryAnimation, participants, markers, List.of(), List.of(), camera,
                Map.of(), List.of(), SceneBlend.Config.NONE, null, 0, 1.0, null, Map.of(), List.of());
    }

    public SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                           List<Participant> participants, List<Marker> markers,
                           List<SoundKeyframe> sounds, List<ParticleKeyframe> particles,
                           BoneTrack camera) {
        this(id, length, primaryAnimation, participants, markers, sounds, particles, camera,
                Map.of(), List.of(), SceneBlend.Config.NONE, null, 0, 1.0, null, Map.of(), List.of());
    }

    public SceneDefinition(SceneId id, double length, JsonObject primaryAnimation,
                           List<Participant> participants, List<Marker> markers,
                           List<SoundKeyframe> sounds, List<ParticleKeyframe> particles,
                           BoneTrack camera,
                           Map<String, TargetAnchor.Spec> anchors,
                           List<SceneBranch.Rule> branches,
                           SceneBlend.Config blend) {
        this(id, length, primaryAnimation, participants, markers, sounds, particles, camera,
                anchors, branches, blend, null, 0, 1.0, null, Map.of(), List.of());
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

    /** Declarative virtual prop blueprint authored inside a scene JSON. */
    public record PropBlueprint(String id, AssetKind kind, String assetId, String attachRole, String attachSocket,
                                net.minecraft.world.phys.Vec3 offsetPx, net.minecraft.world.phys.Vec3 rotationDeg,
                                net.minecraft.world.phys.Vec3 scale) {
        public SceneProp.Spec toItemSpec(net.minecraft.world.item.ItemStack stack) {
            return new SceneProp.Spec(id, stack, null, attachRole, attachSocket, offsetPx, rotationDeg, scale);
        }
    }

    public record Marker(double seconds, String instruction) {}

    public record SoundKeyframe(double seconds, String role, String effect, String locator,
                                com.kltyton.interactiveanimation.scene.molang.MolangExpression volume,
                                com.kltyton.interactiveanimation.scene.molang.MolangExpression pitch,
                                com.kltyton.interactiveanimation.scene.molang.MolangExpression condition,
                                String script) {
        public SoundKeyframe(double seconds, String role, String effect, String locator) {
            this(seconds, role, effect, locator,
                    com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE,
                    com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE,
                    null, "");
        }

        public SoundKeyframe {
            volume = volume == null ? com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE : volume;
            pitch = pitch == null ? com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE : pitch;
            script = script == null ? "" : script;
        }
    }

    public record ParticleKeyframe(double seconds, String role, String effect, String locator, String script,
                                   com.kltyton.interactiveanimation.scene.molang.MolangExpression count,
                                   com.kltyton.interactiveanimation.scene.molang.MolangExpression speed,
                                   AnimationCurve offset,
                                   com.kltyton.interactiveanimation.scene.molang.MolangExpression condition) {
        public ParticleKeyframe(double seconds, String role, String effect, String locator, String script) {
            this(seconds, role, effect, locator, script,
                    com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE,
                    com.kltyton.interactiveanimation.scene.molang.MolangExpression.ZERO,
                    null, null);
        }

        public ParticleKeyframe {
            script = script == null ? "" : script;
            count = count == null ? com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE : count;
            speed = speed == null ? com.kltyton.interactiveanimation.scene.molang.MolangExpression.ZERO : speed;
        }
    }
}
