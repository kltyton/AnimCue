package com.kltyton.interactiveanimation.client.compat.sbm;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class SbmV1CommonPoseBridge {
    private SbmV1CommonPoseBridge() {}

    static Runnable apply(ClientActor actor, Object model) {
        if (!(model instanceof BedrockModel bedrock)) return null;
        if (!actor.hasActivePose()) return () -> {};
        Map<String, BedrockBone> boneMap = bedrock.getBoneMap();
        if (boneMap == null || boneMap.isEmpty()) return () -> {};

        float w = actor.boneBlendWeight();
        Set<String> boneNames = new LinkedHashSet<>(actor.bones().keySet());
        boneNames.addAll(actor.ikOverrides().keySet());
        List<Runnable> restores = new ArrayList<>();

        for (String name : boneNames) {
            BedrockBone bone = boneMap.get(name);
            if (bone == null) continue;
            float px = bone.x, py = bone.y, pz = bone.z;
            Quaternionf savedRot = bone.rotation != null ? new Quaternionf(bone.rotation) : null;
            Vector3f savedEuler = bone.rotationInEuler != null ? new Vector3f(bone.rotationInEuler) : null;
            float sx = bone.xScale, sy = bone.yScale, sz = bone.zScale;
            restores.add(() -> {
                bone.x = px;
                bone.y = py;
                bone.z = pz;
                if (savedRot != null) bone.rotation.set(savedRot);
                if (savedEuler != null) bone.rotationInEuler.set(savedEuler);
                bone.xScale = sx;
                bone.yScale = sy;
                bone.zScale = sz;
            });

            BoneTrack track = actor.bones().get(name);
            if (track != null) {
                var pose = actor.sampleBone(name, track);
                if (track.hasPosition()) {
                    bone.x -= (float) pose.position().x * w;
                    bone.y += (float) pose.position().y * w;
                    bone.z += (float) pose.position().z * w;
                }
                if (track.hasRotation()) {
                    float rx = (float) -Math.toRadians(pose.rotation().x) * w;
                    float ry = (float) -Math.toRadians(pose.rotation().y) * w;
                    float rz = (float) Math.toRadians(pose.rotation().z) * w;
                    if (bone.rotation != null) bone.rotation.rotateXYZ(rx, ry, rz);
                    if (bone.rotationInEuler != null) bone.rotationInEuler.add(rx, ry, rz);
                }
                if (track.hasScale()) {
                    if (bone.xScale == 0.0F && bone.yScale == 0.0F && bone.zScale == 0.0F) {
                        bone.xScale = 1.0F; bone.yScale = 1.0F; bone.zScale = 1.0F;
                    }
                    bone.xScale *= BlendEvaluator.lerp(1.0F, (float) pose.scale().x, w);
                    bone.yScale *= BlendEvaluator.lerp(1.0F, (float) pose.scale().y, w);
                    bone.zScale *= BlendEvaluator.lerp(1.0F, (float) pose.scale().z, w);
                }
            }

            SolvedBoneOverride ik = actor.ikOverride(name);
            if (ik != null && ik.weight() > 1e-4F) {
                float ikW = ik.weight() * w;
                if (ik.hasPosition()) {
                    bone.x -= (float) ik.positionDeltaPx().x * ikW;
                    bone.y += (float) ik.positionDeltaPx().y * ikW;
                    bone.z += (float) ik.positionDeltaPx().z * ikW;
                }
                if (ik.hasRotation()) {
                    float ikRx = (float) -Math.toRadians(ik.rotationDeg().x) * ikW;
                    float ikRy = (float) -Math.toRadians(ik.rotationDeg().y) * ikW;
                    float ikRz = (float) Math.toRadians(ik.rotationDeg().z) * ikW;
                    if (bone.rotation != null) bone.rotation.rotateXYZ(ikRx, ikRy, ikRz);
                    if (bone.rotationInEuler != null) bone.rotationInEuler.add(ikRx, ikRy, ikRz);
                }
            }
        }
        return () -> {
            for (int i = restores.size() - 1; i >= 0; i--) restores.get(i).run();
        };
    }
}
