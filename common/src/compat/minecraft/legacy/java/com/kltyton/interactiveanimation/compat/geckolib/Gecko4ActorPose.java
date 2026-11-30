package com.kltyton.interactiveanimation.compat.geckolib;

import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import software.bernie.geckolib.model.GeoModel;

public final class Gecko4ActorPose {
    private Gecko4ActorPose() {}

    public static void apply(GeoModel<?> model, Object animatable) {
        if (animatable instanceof Entity entity && BoneTransformCache.isSubscribed(entity.getId())) {
            captureSubscribedBones(model, entity);
        }
        var actor = LegacyActorRenderer.current();
        if (actor == null || actor.visual() != animatable || !actor.hasActivePose()) return;
        float w = actor.boneBlendWeight();
        Set<String> boneNames = new LinkedHashSet<>(actor.bones().keySet());
        boneNames.addAll(actor.ikOverrides().keySet());

        for (String name : boneNames) {
            var bone = model.getBone(name).orElse(null);
            if (bone == null) {
                if (actor.bones().containsKey(name)) actor.missingBone(name);
                continue;
            }
            float x = bone.getPosX(), y = bone.getPosY(), z = bone.getPosZ();
            float rx = bone.getRotX(), ry = bone.getRotY(), rz = bone.getRotZ();
            float sx = bone.getScaleX(), sy = bone.getScaleY(), sz = bone.getScaleZ();
            LegacyActorRenderer.restoreAfterDraw(() -> {
                bone.setPosX(x); bone.setPosY(y); bone.setPosZ(z);
                bone.updateRotation(rx, ry, rz);
                bone.setScaleX(sx); bone.setScaleY(sy); bone.setScaleZ(sz);
            });

            float outX = x, outY = y, outZ = z;
            float outRx = rx, outRy = ry, outRz = rz;
            float outSx = sx, outSy = sy, outSz = sz;
            BoneTrack track = actor.bones().get(name);
            if (track != null) {
                var pose = actor.sampleBone(name, track);
                if (track.hasPosition()) {
                    outX = BlendEvaluator.lerp(x, (float) -pose.position().x, w);
                    outY = BlendEvaluator.lerp(y, (float) pose.position().y, w);
                    outZ = BlendEvaluator.lerp(z, (float) pose.position().z, w);
                }
                if (track.hasRotation()) {
                    outRx = BlendEvaluator.lerpAngleRad(rx, (float) -Math.toRadians(pose.rotation().x), w);
                    outRy = BlendEvaluator.lerpAngleRad(ry, (float) -Math.toRadians(pose.rotation().y), w);
                    outRz = BlendEvaluator.lerpAngleRad(rz, (float) Math.toRadians(pose.rotation().z), w);
                }
                if (track.hasScale()) {
                    outSx = BlendEvaluator.lerp(sx, (float) pose.scale().x, w);
                    outSy = BlendEvaluator.lerp(sy, (float) pose.scale().y, w);
                    outSz = BlendEvaluator.lerp(sz, (float) pose.scale().z, w);
                }
            }
            SolvedBoneOverride ik = actor.ikOverride(name);
            if (ik != null && ik.weight() > 1e-4F) {
                float ikW = ik.weight() * w;
                if (ik.hasPosition()) {
                    outX -= (float) ik.positionDeltaPx().x * ikW;
                    outY += (float) ik.positionDeltaPx().y * ikW;
                    outZ += (float) ik.positionDeltaPx().z * ikW;
                }
                if (ik.hasRotation()) {
                    float ikRx = (float) -Math.toRadians(ik.rotationDeg().x);
                    float ikRy = (float) -Math.toRadians(ik.rotationDeg().y);
                    float ikRz = (float) Math.toRadians(ik.rotationDeg().z);
                    if (ik.additiveRotation()) {
                        outRx += ikRx * ikW;
                        outRy += ikRy * ikW;
                        outRz += ikRz * ikW;
                    } else {
                        outRx = BlendEvaluator.lerpAngleRad(outRx, ikRx, ikW);
                        outRy = BlendEvaluator.lerpAngleRad(outRy, ikRy, ikW);
                        outRz = BlendEvaluator.lerpAngleRad(outRz, ikRz, ikW);
                    }
                }
            }
            bone.setPosX(outX); bone.setPosY(outY); bone.setPosZ(outZ);
            bone.updateRotation(outRx, outRy, outRz);
            bone.setScaleX(outSx); bone.setScaleY(outSy); bone.setScaleZ(outSz);
        }
    }

    private static void captureSubscribedBones(GeoModel<?> model, Entity entity) {
        var processor = model.getAnimationProcessor();
        if (processor == null) return;
        for (var raw : processor.getRegisteredBones()) {
            if (!(raw instanceof software.bernie.geckolib.cache.object.GeoBone bone)) continue;
            var wp = bone.getWorldPosition();
            if (wp == null) continue;
            Vec3 pos = new Vec3(wp.x, wp.y, wp.z);
            Quaternionf rot = new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
            Vec3 scale = new Vec3(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
            BoneTransformCache.record(entity.getId(), bone.getName(), pos, rot, scale);
        }
    }
}
