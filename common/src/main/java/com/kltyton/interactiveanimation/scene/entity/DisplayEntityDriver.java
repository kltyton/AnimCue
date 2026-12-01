package com.kltyton.interactiveanimation.scene.entity;

import com.kltyton.interactiveanimation.mixin.DisplayEntityInvoker;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Native driver for vanilla {@link Display} entities ({@code BlockDisplay}, {@code ItemDisplay},
 * {@code TextDisplay}) (A20).
 *
 * <p>Applies both world-space entity root positioning and native {@link Transformation}
 * (translation, rotation quaternion, scale) via {@link DisplayEntityInvoker} with zero reflection.</p>
 */
public final class DisplayEntityDriver {
    private static final Transformation IDENTITY = new Transformation(
            new Vector3f(0.0F, 0.0F, 0.0F),
            new Quaternionf(),
            new Vector3f(1.0F, 1.0F, 1.0F),
            new Quaternionf());

    private DisplayEntityDriver() {}

    public static boolean isDisplayEntity(Entity entity) {
        return entity instanceof Display;
    }

    /**
     * Converts a local {@link BoneTrack.Pose} (position in blocks, Euler rotation in degrees, scale)
     * into a Minecraft {@link Transformation}.
     */
    public static Transformation toTransformation(BoneTrack.Pose localPose) {
        if (localPose == null) {
            return IDENTITY;
        }
        Vec3 p = localPose.position();
        Vec3 r = localPose.rotation();
        Vec3 s = localPose.scale();
        Vector3f translation = new Vector3f(
                finiteFloat(p.x, 0.0F),
                finiteFloat(p.y, 0.0F),
                finiteFloat(p.z, 0.0F));
        Quaternionf leftRot = new Quaternionf().rotationZYX(
                (float) Math.toRadians(finiteFloat(r.z, 0.0F)),
                (float) Math.toRadians(finiteFloat(r.y, 0.0F)),
                (float) Math.toRadians(finiteFloat(r.x, 0.0F)));
        Vector3f scale = new Vector3f(
                Math.max(1e-4F, finiteFloat(s.x, 1.0F)),
                Math.max(1e-4F, finiteFloat(s.y, 1.0F)),
                Math.max(1e-4F, finiteFloat(s.z, 1.0F)));
        return new Transformation(translation, leftRot, scale, new Quaternionf());
    }

    /**
     * Applies world root position/yaw and local {@link Transformation} to a {@link Display} entity.
     *
     * @param entity    the target entity (no-op if not a {@link Display})
     * @param worldPose world-space pose (position & yaw/pitch/roll & scale)
     * @return true if the entity was a {@link Display} and was updated
     */
    public static boolean applyPose(Entity entity, BoneTrack.Pose worldPose) {
        if (!(entity instanceof Display display) || worldPose == null) return false;
        Vec3 pos = worldPose.position();
        Vec3 rot = worldPose.rotation();
        display.setPos(pos.x, pos.y, pos.z);
        display.setYRot(finiteFloat(rot.y, 0.0F));
        display.setXRot(finiteFloat(rot.x, 0.0F));
        // Apply roll + scale via native Display Transformation (preserving world yaw/pitch on entity).
        BoneTrack.Pose transformDelta = new BoneTrack.Pose(
                Vec3.ZERO,
                new Vec3(0.0, 0.0, rot.z),
                worldPose.scale());
        ((DisplayEntityInvoker) display).interactiveAnimation$setTransformation(toTransformation(transformDelta));
        return true;
    }

    /**
     * Applies an explicit local {@link BoneTrack.Pose} directly as the {@link Display}'s
     * {@link Transformation} without moving the entity root.
     */
    public static boolean applyLocalTransformation(Entity entity, BoneTrack.Pose localPose) {
        if (!(entity instanceof Display display) || localPose == null) return false;
        ((DisplayEntityInvoker) display).interactiveAnimation$setTransformation(toTransformation(localPose));
        return true;
    }

    /** Resets a {@link Display} entity's transformation back to identity on scene release. */
    public static boolean resetTransformation(Entity entity) {
        if (!(entity instanceof Display display)) return false;
        ((DisplayEntityInvoker) display).interactiveAnimation$setTransformation(IDENTITY);
        return true;
    }

    private static float finiteFloat(double value, float fallback) {
        return Double.isFinite(value) ? (float) value : fallback;
    }
}
