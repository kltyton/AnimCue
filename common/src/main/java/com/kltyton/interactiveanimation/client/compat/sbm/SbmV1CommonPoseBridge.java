package com.kltyton.interactiveanimation.client.compat.sbm;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class SbmV1CommonPoseBridge {
    private SbmV1CommonPoseBridge() {}

    static Runnable apply(ClientActor actor, Object model) {
        if (!(model instanceof BedrockModel bedrock)) return null;
        Map<String, BedrockBone> boneMap = bedrock.getBoneMap();
        if (boneMap == null || boneMap.isEmpty()) return () -> {};

        List<Runnable> restores = new ArrayList<>();
        double seconds = actor.seconds();
        actor.bones().forEach((name, track) -> {
            BedrockBone bone = boneMap.get(name);
            if (bone == null) return;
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

            var pose = track.sample(seconds);
            if (track.hasPosition()) {
                bone.x -= (float) pose.position().x;
                bone.y += (float) pose.position().y;
                bone.z += (float) pose.position().z;
            }
            if (track.hasRotation()) {
                float rx = (float) -Math.toRadians(pose.rotation().x);
                float ry = (float) -Math.toRadians(pose.rotation().y);
                float rz = (float) Math.toRadians(pose.rotation().z);
                if (bone.rotation != null) bone.rotation.rotateXYZ(rx, ry, rz);
                if (bone.rotationInEuler != null) bone.rotationInEuler.add(rx, ry, rz);
            }
            if (track.hasScale()) {
                if (bone.xScale == 0.0F && bone.yScale == 0.0F && bone.zScale == 0.0F) {
                    bone.xScale = 1.0F;
                    bone.yScale = 1.0F;
                    bone.zScale = 1.0F;
                }
                bone.xScale *= (float) pose.scale().x;
                bone.yScale *= (float) pose.scale().y;
                bone.zScale *= (float) pose.scale().z;
            }
        });
        return () -> {
            for (int i = restores.size() - 1; i >= 0; i--) restores.get(i).run();
        };
    }
}
