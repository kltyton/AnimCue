package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * Protocol-v3 wire-compatible incremental/delta frame filter and pose quantizer (A03).
 * Eliminates redundant stationary network packets per viewer while guaranteeing immediate transmission
 * on state transitions, detached-mask updates, tickrate changes, or heartbeat expiry.
 */
public final class DeltaFrameCodec {
    private static final double POS_QUANT_INV = 1024.0;
    private static final double ROT_QUANT_INV = 64.0;
    private static final double SCALE_QUANT_INV = 256.0;
    private static final double DEFAULT_POS_EPSILON_SQ = 1.0e-5;
    private static final double DEFAULT_ROT_EPSILON_SQ = 0.04;
    private static final double DEFAULT_SCALE_EPSILON_SQ = 1.0e-4;
    private static final int DEFAULT_MAX_SKIP_TICKS = 4;

    private final double posEpsilonSq;
    private final double rotEpsilonSq;
    private final double scaleEpsilonSq;
    private final int maxSkipTicks;
    private final Map<UUID, ViewerState> viewerStates = new HashMap<>();

    public DeltaFrameCodec() {
        this(DEFAULT_POS_EPSILON_SQ, DEFAULT_ROT_EPSILON_SQ, DEFAULT_SCALE_EPSILON_SQ, DEFAULT_MAX_SKIP_TICKS);
    }

    public DeltaFrameCodec(double posEpsilonSq, double rotEpsilonSq, double scaleEpsilonSq, int maxSkipTicks) {
        this.posEpsilonSq = Math.max(0.0, posEpsilonSq);
        this.rotEpsilonSq = Math.max(0.0, rotEpsilonSq);
        this.scaleEpsilonSq = Math.max(0.0, scaleEpsilonSq);
        this.maxSkipTicks = Math.max(1, maxSkipTicks);
    }

    /** Quantizes poses cleanly to eliminate floating-point noise before compression and transmission. */
    public static List<BoneTrack.Pose> quantize(List<BoneTrack.Pose> poses) {
        if (poses == null || poses.isEmpty()) return List.of();
        List<BoneTrack.Pose> out = new ArrayList<>(poses.size());
        for (BoneTrack.Pose p : poses) {
            out.add(new BoneTrack.Pose(
                    quantizeVec(p.position(), POS_QUANT_INV),
                    quantizeVec(p.rotation(), ROT_QUANT_INV),
                    quantizeVec(p.scale(), SCALE_QUANT_INV)));
        }
        return out;
    }

    /**
     * Decides whether a viewer needs this frame transmitted or if it can be safely suppressed as a redundant delta.
     * Always returns {@code true} on first frame, approaching change, rate change, detached-mask change,
     * significant pose delta, or after {@code maxSkipTicks} consecutive skips (heartbeat).
     */
    public boolean shouldTransmit(UUID viewerId, ScenePacket.Frame frame, boolean force) {
        if (viewerId == null || frame == null) return true;
        ViewerState state = viewerStates.get(viewerId);
        if (force || state == null) {
            viewerStates.put(viewerId, ViewerState.from(frame));
            return true;
        }
        if (state.skipped >= maxSkipTicks
                || state.epoch != frame.epoch()
                || state.approaching != frame.approaching()
                || state.detachedMask != frame.detachedMask()
                || state.visualOnlyMask != frame.visualOnlyMask()
                || Math.abs(state.playbackRate - frame.playbackRate()) > 1.0e-3F
                || Math.abs(frame.seconds() - state.seconds) > 0.25
                || posesDiffer(state.poses, frame.poses())) {
            viewerStates.put(viewerId, ViewerState.from(frame));
            return true;
        }
        state.skipped++;
        return false;
    }

    public void resetViewer(UUID viewerId) {
        if (viewerId != null) viewerStates.remove(viewerId);
    }

    public void clear() {
        viewerStates.clear();
    }

    private boolean posesDiffer(List<BoneTrack.Pose> a, List<BoneTrack.Pose> b) {
        if (a.size() != b.size()) return true;
        for (int i = 0; i < a.size(); i++) {
            BoneTrack.Pose pa = a.get(i);
            BoneTrack.Pose pb = b.get(i);
            if (pa.position().distanceToSqr(pb.position()) > posEpsilonSq) return true;
            if (pa.rotation().distanceToSqr(pb.rotation()) > rotEpsilonSq) return true;
            if (pa.scale().distanceToSqr(pb.scale()) > scaleEpsilonSq) return true;
        }
        return false;
    }

    private static Vec3 quantizeVec(Vec3 v, double inv) {
        return new Vec3(
                Math.rint(v.x * inv) / inv,
                Math.rint(v.y * inv) / inv,
                Math.rint(v.z * inv) / inv);
    }

    private static final class ViewerState {
        final double seconds;
        final boolean approaching;
        final float playbackRate;
        final long detachedMask;
        final long visualOnlyMask;
        final int epoch;
        final List<BoneTrack.Pose> poses;
        int skipped;

        private ViewerState(double seconds, boolean approaching, float playbackRate,
                            long detachedMask, long visualOnlyMask, int epoch, List<BoneTrack.Pose> poses) {
            this.seconds = seconds;
            this.approaching = approaching;
            this.playbackRate = playbackRate;
            this.detachedMask = detachedMask;
            this.visualOnlyMask = visualOnlyMask;
            this.epoch = epoch;
            this.poses = List.copyOf(poses);
        }

        static ViewerState from(ScenePacket.Frame frame) {
            return new ViewerState(frame.seconds(), frame.approaching(), frame.playbackRate(),
                    frame.detachedMask(), frame.visualOnlyMask(), frame.epoch(), frame.poses());
        }
    }
}
