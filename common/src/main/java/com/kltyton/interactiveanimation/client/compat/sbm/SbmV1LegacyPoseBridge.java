package com.kltyton.interactiveanimation.client.compat.sbm;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.bedrock.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.bedrock.model.BedrockModel;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class SbmV1LegacyPoseBridge {
    private SbmV1LegacyPoseBridge() {}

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
            float rx = bone.xRot, ry = bone.yRot, rz = bone.zRot;
            float sx = bone.xScale, sy = bone.yScale, sz = bone.zScale;
            restores.add(() -> {
                bone.x = px;
                bone.y = py;
                bone.z = pz;
                bone.xRot = rx;
                bone.yRot = ry;
                bone.zRot = rz;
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
                bone.xRot -= (float) Math.toRadians(pose.rotation().x);
                bone.yRot -= (float) Math.toRadians(pose.rotation().y);
                bone.zRot += (float) Math.toRadians(pose.rotation().z);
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
