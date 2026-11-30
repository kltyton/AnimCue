package com.kltyton.interactiveanimation.client.compat.sbm;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.bedrock.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.bedrock.model.BedrockModel;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SbmV1LegacyPoseBridge {
    private SbmV1LegacyPoseBridge() {}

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
            float rx = bone.xRot, ry = bone.yRot, rz = bone.zRot;
            float sx = bone.xScale, sy = bone.yScale, sz = bone.zScale;
            restores.add(() -> {
                bone.x = px; bone.y = py; bone.z = pz;
                bone.xRot = rx; bone.yRot = ry; bone.zRot = rz;
                bone.xScale = sx; bone.yScale = sy; bone.zScale = sz;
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
                    bone.xRot -= (float) Math.toRadians(pose.rotation().x) * w;
                    bone.yRot -= (float) Math.toRadians(pose.rotation().y) * w;
                    bone.zRot += (float) Math.toRadians(pose.rotation().z) * w;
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
                    float ikRx = (float) -Math.toRadians(ik.rotationDeg().x);
                    float ikRy = (float) -Math.toRadians(ik.rotationDeg().y);
                    float ikRz = (float) Math.toRadians(ik.rotationDeg().z);
                    if (ik.additiveRotation()) {
                        bone.xRot += ikRx * ikW;
                        bone.yRot += ikRy * ikW;
                        bone.zRot += ikRz * ikW;
                    } else {
                        bone.xRot = BlendEvaluator.lerpAngleRad(bone.xRot, ikRx, ikW);
                        bone.yRot = BlendEvaluator.lerpAngleRad(bone.yRot, ikRy, ikW);
                        bone.zRot = BlendEvaluator.lerpAngleRad(bone.zRot, ikRz, ikW);
                    }
                }
            }
        }
        return () -> {
            for (int i = restores.size() - 1; i >= 0; i--) restores.get(i).run();
        };
    }
}
