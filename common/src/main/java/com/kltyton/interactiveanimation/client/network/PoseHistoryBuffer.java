package com.kltyton.interactiveanimation.client.network;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Bounded ring buffer of authoritative remote scene frames.
 * Supports out-of-order rejection, exact shortest-arc intra-frame interpolation,
 * and smooth damped velocity extrapolation.
 */
public final class PoseHistoryBuffer {
    public record Sample(int sequence, double seconds, boolean approaching,
                         List<BoneTrack.Pose> poses, long detachedMask) {}

    private static final int CAPACITY = 12;
    private final ArrayList<Sample> samples = new ArrayList<>(CAPACITY);
    private int lastSequence = Integer.MIN_VALUE;

    public boolean offer(int sequence, double seconds, boolean approaching,
                         List<BoneTrack.Pose> poses, long detachedMask) {
        if (sequence > 0 && lastSequence > 0 && sequence <= lastSequence) {
            return false; // Reject out-of-order or duplicate stale frame.
        }
        lastSequence = sequence;
        // If time jumped backward (e.g. loop or branch reset), clear history cleanly.
        if (!samples.isEmpty() && seconds < samples.get(samples.size() - 1).seconds() - 0.05) {
            samples.clear();
        }
        if (samples.size() == CAPACITY) samples.remove(0);
        samples.add(new Sample(sequence, seconds, approaching, List.copyOf(poses), detachedMask));
        return true;
    }

    public void reset() {
        samples.clear();
        lastSequence = Integer.MIN_VALUE;
    }

    public boolean isEmpty() {
        return samples.isEmpty();
    }

    public Sample latest() {
        return samples.isEmpty() ? null : samples.get(samples.size() - 1);
    }

    public BoneTrack.Pose sampleRole(int roleIndex, double querySeconds, double maxExtrapolationSeconds) {
        if (samples.isEmpty()) return BoneTrack.IDENTITY;
        Sample first = samples.get(0);
        if (samples.size() == 1 || querySeconds <= first.seconds()) {
            return first.poses().get(roleIndex);
        }
        Sample last = samples.get(samples.size() - 1);
        if (querySeconds <= last.seconds()) {
            for (int i = samples.size() - 1; i >= 1; i--) {
                Sample b = samples.get(i);
                Sample a = samples.get(i - 1);
                if (querySeconds >= a.seconds()) {
                    double span = b.seconds() - a.seconds();
                    if (span <= 1e-6) return b.poses().get(roleIndex);
                    double frac = Math.max(0.0, Math.min(1.0, (querySeconds - a.seconds()) / span));
                    return lerpRootPose(a.poses().get(roleIndex), b.poses().get(roleIndex), frac);
                }
            }
            return last.poses().get(roleIndex);
        }

        // Bounded damped extrapolation ahead of latest authoritative frame (used on high-RTT lead or packet jitter).
        double dt = Math.min(maxExtrapolationSeconds, querySeconds - last.seconds());
        if (dt <= 1e-6 || maxExtrapolationSeconds <= 1e-6) return last.poses().get(roleIndex);
        Sample prev = samples.get(samples.size() - 2);
        double span = last.seconds() - prev.seconds();
        if (span <= 1e-5 || prev.approaching() != last.approaching()) {
            return last.poses().get(roleIndex);
        }
        BoneTrack.Pose pPrev = prev.poses().get(roleIndex);
        BoneTrack.Pose pLast = last.poses().get(roleIndex);
        double ratio = (dt / span) * (1.0 - 0.35 * (dt / maxExtrapolationSeconds));
        Vec3 pos = pLast.position().add(pLast.position().subtract(pPrev.position()).scale(ratio));
        Vec3 rot = new Vec3(
                pLast.rotation().x + wrapDeltaDeg(pPrev.rotation().x, pLast.rotation().x) * ratio,
                pLast.rotation().y + wrapDeltaDeg(pPrev.rotation().y, pLast.rotation().y) * ratio,
                pLast.rotation().z + wrapDeltaDeg(pPrev.rotation().z, pLast.rotation().z) * ratio);
        Vec3 scale = pLast.scale().add(pLast.scale().subtract(pPrev.scale()).scale(ratio));
        return new BoneTrack.Pose(pos, rot, scale);
    }

    private static BoneTrack.Pose lerpRootPose(BoneTrack.Pose a, BoneTrack.Pose b, double frac) {
        Vec3 pos = a.position().lerp(b.position(), frac);
        Vec3 rot = new Vec3(
                BlendEvaluator.lerpAngleDeg(a.rotation().x, b.rotation().x, frac),
                BlendEvaluator.lerpAngleDeg(a.rotation().y, b.rotation().y, frac),
                BlendEvaluator.lerpAngleDeg(a.rotation().z, b.rotation().z, frac));
        Vec3 scale = a.scale().lerp(b.scale(), frac);
        return new BoneTrack.Pose(pos, rot, scale);
    }

    private static double wrapDeltaDeg(double fromDeg, double toDeg) {
        double delta = (toDeg - fromDeg) % 360.0;
        if (delta > 180.0) delta -= 360.0;
        if (delta < -180.0) delta += 360.0;
        return delta;
    }
}
