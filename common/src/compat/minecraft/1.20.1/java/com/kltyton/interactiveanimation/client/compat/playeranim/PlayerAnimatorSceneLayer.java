package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import net.minecraft.world.entity.Entity;

final class PlayerAnimatorSceneLayer implements IAnimation {
    private final Entity player;
    private float partialTick;

    PlayerAnimatorSceneLayer(Entity player) {
        this.player = player;
    }

    @Override
    public void setupAnim(float tickDelta) {
        this.partialTick = tickDelta;
    }

    @Override
    public boolean isActive() {
        ClientActor actor = ClientScenes.actor(player, partialTick);
        return actor != null && actor.hasActivePose();
    }

    @Override
    public Vec3f get3DTransform(String modelName, TransformType type, float tickDelta, Vec3f value0) {
        ClientActor actor = ClientScenes.actor(player, tickDelta);
        if (actor == null || !actor.hasActivePose()) return value0;
        var bones = actor.bones();
        String canonicalName = switch (modelName) {
            case "body" -> bones.containsKey("torso") ? "body" : null;
            case "torso" -> bones.containsKey("torso") ? "torso" : "body";
            case "head" -> "head";
            case "rightArm" -> "right_arm";
            case "leftArm" -> "left_arm";
            case "rightLeg" -> "right_leg";
            case "leftLeg" -> "left_leg";
            case "rightItem" -> "right_item";
            case "leftItem" -> "left_item";
            default -> modelName;
        };
        BoneTrack track = canonicalName == null ? null : bones.get(canonicalName);
        SolvedBoneOverride ik = canonicalName == null ? null : actor.ikOverride(canonicalName);
        if (track == null && ik == null) {
            return modelName.equals("body") ? Vec3f.ZERO : value0;
        }
        float w = actor.boneBlendWeight();
        return switch (type) {
            case POSITION -> {
                float x = value0.getX();
                float y = value0.getY();
                float z = value0.getZ();
                if (track != null && track.hasPosition()) {
                    var pose = actor.sampleBone(canonicalName, track);
                    Vec3f base = basePosition(modelName);
                    x = BlendEvaluator.lerp(x, base.getX() + (float) pose.position().x, w);
                    y = BlendEvaluator.lerp(y, base.getY() - (float) pose.position().y, w);
                    z = BlendEvaluator.lerp(z, base.getZ() + (float) pose.position().z, w);
                }
                if (ik != null && ik.hasPosition() && ik.weight() > 1e-4F) {
                    float ikW = ik.weight() * w;
                    x += (float) ik.positionDeltaPx().x * ikW;
                    y -= (float) ik.positionDeltaPx().y * ikW;
                    z += (float) ik.positionDeltaPx().z * ikW;
                }
                yield new Vec3f(x, y, z);
            }
            case ROTATION -> {
                float rx = value0.getX();
                float ry = value0.getY();
                float rz = value0.getZ();
                if (track != null && track.hasRotation()) {
                    var pose = actor.sampleBone(canonicalName, track);
                    rx = BlendEvaluator.lerpAngleRad(rx, radians(pose.rotation().x), w);
                    ry = BlendEvaluator.lerpAngleRad(ry, radians(pose.rotation().y), w);
                    rz = BlendEvaluator.lerpAngleRad(rz, radians(pose.rotation().z), w);
                }
                if (ik != null && ik.hasRotation() && ik.weight() > 1e-4F) {
                    float ikW = ik.weight() * w;
                    float ikRx = radians(ik.rotationDeg().x);
                    float ikRy = radians(ik.rotationDeg().y);
                    float ikRz = radians(ik.rotationDeg().z);
                    if (ik.additiveRotation()) {
                        rx += ikRx * ikW;
                        ry += ikRy * ikW;
                        rz += ikRz * ikW;
                    } else {
                        rx = BlendEvaluator.lerpAngleRad(rx, ikRx, ikW);
                        ry = BlendEvaluator.lerpAngleRad(ry, ikRy, ikW);
                        rz = BlendEvaluator.lerpAngleRad(rz, ikRz, ikW);
                    }
                }
                yield new Vec3f(rx, ry, rz);
            }
            case BEND -> {
                float bendVal = value0.getY();
                if (track != null && track.hasBend()) {
                    var bend = actor.sampleBend(canonicalName, track);
                    bendVal = BlendEvaluator.lerp(bendVal, radians(bend.x), w);
                }
                if (ik != null && ik.hasBend() && ik.weight() > 1e-4F) {
                    bendVal = BlendEvaluator.lerp(bendVal, radians(ik.bendDeg().x), ik.weight() * w);
                }
                yield new Vec3f(0.0F, bendVal, 0.0F);
            }
        };
    }

    private static Vec3f basePosition(String modelName) {
        return switch (modelName) {
            case "rightArm" -> new Vec3f(-5.0F, 2.0F, 0.0F);
            case "leftArm" -> new Vec3f(5.0F, 2.0F, 0.0F);
            case "rightLeg" -> new Vec3f(-1.9F, 12.0F, 0.0F);
            case "leftLeg" -> new Vec3f(1.9F, 12.0F, 0.0F);
            default -> Vec3f.ZERO;
        };
    }

    private static float radians(double degrees) {
        return (float) Math.toRadians(degrees);
    }
}
