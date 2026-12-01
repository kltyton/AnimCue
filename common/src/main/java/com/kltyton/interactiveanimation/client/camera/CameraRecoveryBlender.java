package com.kltyton.interactiveanimation.client.camera;

import com.kltyton.interactiveanimation.api.SceneBlend;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Smooth post-scene camera recovery blender (A21).
 *
 * <p>Records the last camera transform applied while an interactive scene controlled the camera.
 * Once the scene ends or cancels, smoothly blends from that recorded camera transform back to
 * vanilla's live camera over {@link #DEFAULT_RECOVERY_SECONDS} so the player's view never snaps
 * abruptly.</p>
 */
public final class CameraRecoveryBlender {
    public static final double DEFAULT_RECOVERY_SECONDS = 0.25;

    private Vec3 lastPosition;
    private Quaternionf lastRotation;
    private boolean wasActive;
    private boolean recovering;
    private double elapsedSeconds;
    private double durationSeconds = DEFAULT_RECOVERY_SECONDS;

    /** Records an actively driven scene camera transform for smooth future recovery. */
    public void recordActive(Vec3 finalPosition, Quaternionf finalRotation) {
        if (finalPosition == null || finalRotation == null) return;
        this.lastPosition = finalPosition;
        this.lastRotation = new Quaternionf(finalRotation);
        this.wasActive = true;
        this.recovering = false;
        this.elapsedSeconds = 0.0;
    }

    /** Advances recovery timer by {@code deltaSeconds}. Called once per client tick. */
    public void tick(double deltaSeconds) {
        if (recovering && Double.isFinite(deltaSeconds) && deltaSeconds > 0.0) {
            elapsedSeconds += deltaSeconds;
            if (elapsedSeconds >= durationSeconds) {
                reset();
            }
        }
    }

    /**
     * Called when no scene is currently driving the camera. If a scene was active on the previous
     * frame, initiates and applies the smooth recovery blend back to vanilla's {@code vanillaPos}
     * and {@code rotation}.
     *
     * @return the blended camera position, or {@code vanillaPos} when no recovery is active
     */
    public Vec3 applyRecoveryIfNeeded(Vec3 vanillaPos, Quaternionf rotation,
                                      Vector3f forwards, Vector3f up, Vector3f left,
                                      double partialSecondsOffset) {
        if (wasActive && !recovering && lastPosition != null && lastRotation != null) {
            recovering = true;
            wasActive = false;
            elapsedSeconds = 0.0;
        }
        if (!recovering || lastPosition == null || lastRotation == null) {
            return vanillaPos;
        }
        double t = Math.max(0.0, Math.min(1.0, (elapsedSeconds + Math.max(0.0, partialSecondsOffset)) / Math.max(0.02, durationSeconds)));
        float alpha = (float) SceneBlend.Curve.EASE_OUT_QUAD.evaluate(t);
        if (alpha >= 0.9999F) {
            reset();
            return vanillaPos;
        }
        // Blend from last scene transform (alpha=0) -> vanilla transform (alpha=1).
        Quaternionf blendedRot = new Quaternionf(lastRotation).slerp(rotation, alpha);
        rotation.set(blendedRot);
        if (forwards != null) rotation.transform(0, 0, 1, forwards);
        if (up != null) rotation.transform(0, 1, 0, up);
        if (left != null) rotation.transform(1, 0, 0, left);
        return lastPosition.lerp(vanillaPos, alpha);
    }

    public boolean isRecovering() {
        return recovering;
    }

    public void setDurationSeconds(double durationSeconds) {
        if (Double.isFinite(durationSeconds) && durationSeconds >= 0.02) {
            this.durationSeconds = durationSeconds;
        }
    }

    public void reset() {
        this.wasActive = false;
        this.recovering = false;
        this.elapsedSeconds = 0.0;
        this.lastPosition = null;
        this.lastRotation = null;
    }
}
