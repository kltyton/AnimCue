package com.kltyton.interactiveanimation.scene.frame;

import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;

/**
 * Stateful moving reference frame tracker for vehicles, Create contraptions, and Valkyrien Skies ships (A13).
 * Derives 6DoF linear & angular velocity from consecutive frames, smoothly crossfades frame handoffs
 * (e.g. world -> vehicle seat -> ship deck), and degrades gracefully to world space if a carrier disappears.
 */
public final class MovingFrameTracker {
    private WorldFrameRegistry.ReferenceFrame current = WorldFrameRegistry.ReferenceFrame.WORLD;
    private WorldFrameRegistry.ReferenceFrame previous;
    private WorldFrameRegistry.ReferenceFrame transferFrom;
    private double transferDuration;
    private double transferElapsed;
    private boolean carrierLost;

    public WorldFrameRegistry.ReferenceFrame current() {
        return current;
    }

    public boolean isTransferring() {
        return transferFrom != null && transferDuration > 1.0e-5 && transferElapsed < transferDuration;
    }

    public boolean carrierLost() {
        return carrierLost;
    }

    /** Updates the active moving frame for the current tick, deriving angular/linear velocity if omitted. */
    public WorldFrameRegistry.ReferenceFrame update(WorldFrameRegistry.ReferenceFrame sampled, double dtSeconds) {
        if (sampled == null) {
            if (!"world".equals(current.id())) {
                // Carrier disappeared -> hand off cleanly into world space preserving last known world origin.
                carrierLost = true;
                beginTransfer(current, WorldFrameRegistry.ReferenceFrame.WORLD, 0.15);
            }
            advanceTransfer(dtSeconds);
            return current;
        }
        carrierLost = false;
        WorldFrameRegistry.ReferenceFrame enriched = sampled;
        if (previous != null && previous.id().equals(sampled.id()) && dtSeconds > 1.0e-5) {
            Vec3 linVel = sampled.linearVelocity().lengthSqr() > 1.0e-9
                    ? sampled.linearVelocity()
                    : sampled.origin().subtract(previous.origin()).scale(1.0 / dtSeconds);
            Vec3 angVel = sampled.angularVelocityRadPerSec().lengthSqr() > 1.0e-9
                    ? sampled.angularVelocityRadPerSec()
                    : deriveAngularVelocity(previous.orientation(), sampled.orientation(), dtSeconds);
            enriched = new WorldFrameRegistry.ReferenceFrame(
                    sampled.id(), sampled.origin(), sampled.orientation(), linVel, angVel, sampled.sourceMod());
        } else if (previous != null && !previous.id().equals(sampled.id())) {
            beginTransfer(current, enriched, 0.15);
        }
        previous = enriched;
        current = enriched;
        advanceTransfer(dtSeconds);
        return current;
    }

    /** Begins a smooth crossfade transfer between two coordinate frames (e.g. boarding/dismounting a vehicle). */
    public void beginTransfer(WorldFrameRegistry.ReferenceFrame from,
                              WorldFrameRegistry.ReferenceFrame to,
                              double blendSeconds) {
        this.transferFrom = from == null ? WorldFrameRegistry.ReferenceFrame.WORLD : from;
        this.current = to == null ? WorldFrameRegistry.ReferenceFrame.WORLD : to;
        this.transferDuration = Math.max(0.0, blendSeconds);
        this.transferElapsed = 0.0;
    }

    /** Transforms a frame-local actor pose into world space, smoothly blending across active carrier transfers. */
    public BoneTrack.Pose transformToWorld(BoneTrack.Pose localPose) {
        BoneTrack.Pose target = applyFrame(current, localPose);
        if (!isTransferring()) return target;
        double progress = SceneBlend.Curve.SMOOTHSTEP.evaluate(transferElapsed / transferDuration);
        BoneTrack.Pose fromWorld = applyFrame(transferFrom, localPose);
        return fromWorld.lerp(target, progress);
    }

    private void advanceTransfer(double dtSeconds) {
        if (!isTransferring()) return;
        transferElapsed += Math.max(0.0, dtSeconds);
        if (transferElapsed >= transferDuration) {
            transferFrom = null;
            transferDuration = 0.0;
            transferElapsed = 0.0;
        }
    }

    private static BoneTrack.Pose applyFrame(WorldFrameRegistry.ReferenceFrame frame, BoneTrack.Pose localPose) {
        Vec3 worldPos = frame.toWorld(localPose.position());
        Vec3 rot = localPose.rotation();
        Vec3 worldRot = new Vec3(
                rot.x + frame.framePitchDegrees(),
                frame.toWorldYaw((float) rot.y),
                rot.z + frame.frameRollDegrees());
        return new BoneTrack.Pose(worldPos, worldRot, localPose.scale());
    }

    private static Vec3 deriveAngularVelocity(Quaternionf prev, Quaternionf next, double dt) {
        Quaternionf delta = new Quaternionf(next).mul(new Quaternionf(prev).invert()).normalize();
        if (delta.w < 0.0F) delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
        AxisAngle4f aa = new AxisAngle4f();
        delta.get(aa);
        if (Math.abs(aa.angle) < 1.0e-5F) return Vec3.ZERO;
        double rate = aa.angle / dt;
        return new Vec3(aa.x * rate, aa.y * rate, aa.z * rate);
    }
}
