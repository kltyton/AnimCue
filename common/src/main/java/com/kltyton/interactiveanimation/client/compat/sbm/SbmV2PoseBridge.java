package com.kltyton.interactiveanimation.client.compat.sbm;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneTreeInstance;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class SbmV2PoseBridge {
    private SbmV2PoseBridge() {}

    static Runnable apply(ClientActor actor, Object model) {
        if (!(model instanceof BoneTreeInstance instance)) return null;

        List<Runnable> restores = new ArrayList<>();
        double seconds = actor.seconds();
        actor.bones().forEach((name, track) -> {
            BoneState bone = instance.getBone(name);
            if (bone == null) return;
            float px = bone.x, py = bone.y, pz = bone.z;
            Quaternionf savedRot = new Quaternionf(bone.rotation);
            Vector3f savedEuler = new Vector3f(bone.rotationInEuler);
            float sx = bone.xScale, sy = bone.yScale, sz = bone.zScale;
            restores.add(() -> {
                bone.x = px;
                bone.y = py;
                bone.z = pz;
                bone.rotation.set(savedRot);
                bone.rotationInEuler.set(savedEuler);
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
                bone.rotation.rotateXYZ(rx, ry, rz);
                bone.rotationInEuler.add(rx, ry, rz);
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
