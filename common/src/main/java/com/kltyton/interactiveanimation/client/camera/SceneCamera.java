package com.kltyton.interactiveanimation.client.camera;

import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.client.playback.ClientScene;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class SceneCamera {
    private static final CameraRecoveryBlender RECOVERY = new CameraRecoveryBlender();

    private SceneCamera() {}

    public static Vec3 apply(ClientScene.CameraPose camera, Entity player, Quaternionf rotation,
                             Vector3f forwards, Vector3f up, Vector3f left, Vec3 position) {
        float w = Math.max(0.0F, Math.min(1.0F, camera.blendWeight()));
        if (w <= 1e-4F) return position;

        var angles = camera.pose().rotation();
        Quaternionf orientation = new Quaternionf().rotationZYX(
                radians(angles.z), radians(angles.y - camera.baseYaw()), radians(angles.x));
        Quaternionf targetRot = camera.mode() == PlaybackOptions.CameraMode.LOCKED
                ? new Quaternionf(orientation)
                : new Quaternionf(orientation).mul(rotation);
        if (w >= 0.9999F) {
            rotation.set(targetRot);
        } else {
            rotation.slerp(targetRot, w);
        }
        rotation.transform(0, 0, 1, forwards);
        rotation.transform(0, 1, 0, up);
        rotation.transform(1, 0, 0, left);

        Vec3 targetPos;
        if (camera.authored()) targetPos = camera.pose().position();
        else if (!camera.physical()) targetPos = position.add(camera.pose().position().subtract(player.position()));
        else targetPos = position;

        Vec3 blendedPos = w >= 0.9999F ? targetPos : position.lerp(targetPos, w);
        // A21: Prevent authored/offset scene cameras from clipping into solid walls or ceilings.
        if (player != null && player.level() != null && blendedPos.distanceToSqr(position) > 1.0e-4) {
            blendedPos = CameraCollisionSolver.resolve(player.level(), player, player.getEyePosition(), blendedPos);
        }
        RECOVERY.recordActive(blendedPos, rotation);
        return blendedPos;
    }

    /** Smoothly blends the camera back to vanilla after an interactive scene ends or cancels (A21). */
    public static Vec3 applyRecovery(Vec3 vanillaPos, Quaternionf rotation,
                                     Vector3f forwards, Vector3f up, Vector3f left, float partialTick) {
        return RECOVERY.applyRecoveryIfNeeded(vanillaPos, rotation, forwards, up, left,
                Math.max(0.0F, Math.min(1.0F, partialTick)) * 0.05);
    }

    public static void tickRecovery(double deltaSeconds) {
        RECOVERY.tick(deltaSeconds);
    }

    public static void resetRecovery() {
        RECOVERY.reset();
    }

    private static float radians(double degrees) {
        return (float) Math.toRadians(degrees);
    }
}
