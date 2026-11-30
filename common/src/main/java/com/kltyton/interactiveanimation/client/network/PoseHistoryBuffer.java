package com.kltyton.interactiveanimation.client.network;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Bounded ring buffer of authoritative remote scene frames.
 * Supports out-of-order rejection, exact intra-frame interpolation, and damped velocity extrapolation.
 */
public final class PoseHistoryBuffer {
    public record Sample(int sequence, double seconds, boolean approaching,
                         List<BoneTrack.Pose> poses, long detachedMask) {}

    private static final int CAPACITY = 8;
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
                    return a.poses().get(roleIndex).lerp(b.poses().get(roleIndex), frac);
                }
            }
            return last.poses().get(roleIndex);
        }

        // Bounded damped extrapolation ahead of latest authoritative frame.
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
        Vec3 rot = pLast.rotation().add(pLast.rotation().subtract(pPrev.rotation()).scale(ratio));
        Vec3 scale = pLast.scale().add(pLast.scale().subtract(pPrev.scale()).scale(ratio));
        return new BoneTrack.Pose(pos, rot, scale);
    }
}
