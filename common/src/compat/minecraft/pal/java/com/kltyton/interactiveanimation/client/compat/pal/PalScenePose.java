package com.kltyton.interactiveanimation.client.compat.pal;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class PalScenePose {
    private final Entity entity;
    private final boolean extendedBend;
    private float partialTick;

    PalScenePose(Entity entity, boolean extendedBend) {
        this.entity = entity;
        this.extendedBend = extendedBend;
    }

    public void setupAnim(AnimationData data) {
        partialTick = data.getPartialTick();
    }

    public boolean isActive() {
        ClientActor actor = ClientScenes.actor(entity, partialTick);
        return actor != null && actor.hasActivePose();
    }

    public void get3DTransform(PlayerAnimBone bone) {
        ClientActor actor = ClientScenes.actor(entity, partialTick);
        if (actor == null || !actor.hasActivePose()) return;
        String name = bone.getName();
        var bones = actor.bones();
        String effectiveName = switch (name) {
            case "body" -> bones.containsKey("torso") ? "body" : null;
            case "torso" -> bones.containsKey("torso") ? "torso" : "body";
            default -> name;
        };
        var track = effectiveName == null ? null : bones.get(effectiveName);
        SolvedBoneOverride ik = "body".equals(name) && !bones.containsKey("torso") ? null : actor.ikOverride(name);

        if (track == null && ik == null) {
            if (name.equals("body")) {
                PalBoneTransforms.reset(bone);
                if (extendedBend) PalMoreBends.clear(bone);
            }
            return;
        }

        float w = actor.boneBlendWeight();
        Vec3 basePos = PalBoneTransforms.getPosition(bone);
        Vec3 baseRotRad = PalBoneTransforms.getRotationRad(bone);
        Vec3 baseScale = PalBoneTransforms.getScale(bone);
        float baseBend = bone.bend;

        Vec3 outPos = basePos;
        Vec3 outRotRad = baseRotRad;
        Vec3 outScale = baseScale;
        Vec3 outBendRad = new Vec3(baseBend, 0.0, 0.0);
        boolean hasBend = false;

        if (track != null) {
            var pose = actor.sampleBone(effectiveName, track);
            if (track.hasPosition()) outPos = BlendEvaluator.lerpVec(basePos, pose.position(), w);
            if (track.hasRotation()) {
                outRotRad = new Vec3(
                        BlendEvaluator.lerpAngleRad((float) baseRotRad.x, radians(pose.rotation().x), w),
                        BlendEvaluator.lerpAngleRad((float) baseRotRad.y, radians(pose.rotation().y), w),
                        BlendEvaluator.lerpAngleRad((float) baseRotRad.z, radians(pose.rotation().z), w));
            }
            if (track.hasScale()) outScale = BlendEvaluator.lerpVec(baseScale, pose.scale(), w);
            if (track.hasBend()) {
                var bendDeg = actor.sampleBend(effectiveName, track);
                outBendRad = new Vec3(
                        BlendEvaluator.lerp(baseBend, radians(bendDeg.x), w),
                        BlendEvaluator.lerp(0.0F, radians(bendDeg.y), w),
                        BlendEvaluator.lerp(0.0F, radians(bendDeg.z), w));
                hasBend = true;
            }
        }

        if (ik != null && ik.weight() > 1e-4F) {
            float ikW = ik.weight() * w;
            if (ik.hasPosition()) {
                outPos = outPos.add(ik.positionDeltaPx().scale(ikW));
            }
            if (ik.hasRotation()) {
                float ikRx = radians(ik.rotationDeg().x);
                float ikRy = radians(ik.rotationDeg().y);
                float ikRz = radians(ik.rotationDeg().z);
                if (ik.additiveRotation()) {
                    outRotRad = new Vec3(outRotRad.x + ikRx * ikW, outRotRad.y + ikRy * ikW, outRotRad.z + ikRz * ikW);
                } else {
                    outRotRad = new Vec3(
                            BlendEvaluator.lerpAngleRad((float) outRotRad.x, ikRx, ikW),
                            BlendEvaluator.lerpAngleRad((float) outRotRad.y, ikRy, ikW),
                            BlendEvaluator.lerpAngleRad((float) outRotRad.z, ikRz, ikW));
                }
            }
            if (ik.hasBend()) {
                outBendRad = new Vec3(
                        BlendEvaluator.lerp((float) outBendRad.x, radians(ik.bendDeg().x), ikW),
                        BlendEvaluator.lerp((float) outBendRad.y, radians(ik.bendDeg().y), ikW),
                        BlendEvaluator.lerp((float) outBendRad.z, radians(ik.bendDeg().z), ikW));
                hasBend = true;
            }
        }

        PalBoneTransforms.reset(bone);
        if (extendedBend) PalMoreBends.clear(bone);
        PalBoneTransforms.position(bone, outPos);
        PalBoneTransforms.rotationRad(bone, outRotRad);
        PalBoneTransforms.scale(bone, outScale);
        if (hasBend) {
            bone.bend = (float) outBendRad.x;
            if (extendedBend) PalMoreBends.apply(bone, (float) outBendRad.x, (float) outBendRad.y, (float) outBendRad.z);
        }
    }

    private static float radians(double degrees) {
        return (float) Math.toRadians(degrees);
    }
}
