package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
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
        return actor != null && !actor.bones().isEmpty();
    }

    @Override
    public Vec3f get3DTransform(String modelName, TransformType type, float tickDelta, Vec3f value0) {
        ClientActor actor = ClientScenes.actor(player, tickDelta);
        if (actor == null) return value0;
        var bones = actor.bones();
        BoneTrack track = switch (modelName) {
            // PlayerAnimator uses "body" for whole-avatar motion and "torso" for the chest part.
            // Keep "body" neutral when only "body" is authored so interactive_animation:root owns whole-avatar motion.
            case "body" -> bones.containsKey("torso") ? bones.get("body") : null;
            case "torso" -> bones.getOrDefault("torso", bones.get("body"));
            case "head" -> bones.get("head");
            case "rightArm" -> bones.get("right_arm");
            case "leftArm" -> bones.get("left_arm");
            case "rightLeg" -> bones.get("right_leg");
            case "leftLeg" -> bones.get("left_leg");
            case "rightItem" -> bones.get("right_item");
            case "leftItem" -> bones.get("left_item");
            default -> bones.get(modelName);
        };
        if (track == null) {
            return modelName.equals("body") ? Vec3f.ZERO : value0;
        }
        var pose = track.sample(actor.seconds());
        return switch (type) {
            case POSITION -> {
                if (!track.hasPosition()) yield value0;
                Vec3f base = basePosition(modelName);
                yield new Vec3f(
                        base.getX() + (float) pose.position().x,
                        base.getY() - (float) pose.position().y,
                        base.getZ() + (float) pose.position().z
                );
            }
            case ROTATION -> {
                if (!track.hasRotation()) yield value0;
                yield new Vec3f(
                        radians(pose.rotation().x),
                        radians(pose.rotation().y),
                        radians(pose.rotation().z)
                );
            }
            case BEND -> {
                if (!track.hasBend()) yield Vec3f.ZERO;
                var bend = track.bend().sample(actor.seconds());
                yield new Vec3f(0.0F, radians(bend.x), 0.0F);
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
