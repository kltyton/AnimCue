package com.kltyton.interactiveanimation.scene.warp;

import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import net.minecraft.world.phys.Vec3;

/**
 * Anchor-aligned root Motion Warping solver.
 * Adapts authored root trajectories dynamically to live target positions, body sizes, and initial offsets
 * without start-of-scene teleportation or foot-sliding during static beats.
 */
public final class MotionWarpSolver {
    private static final int ARC_SAMPLES = 32;
    private static final double EPSILON = 1e-5;

    private final List<PreparedWindow> windows;
    private final BoneTrack.Pose initialWorldPose;
    private Vec3 carriedOffset = Vec3.ZERO;
    private double carriedYaw;
    private Vec3 lastOutputPos;
    private double lastSolveSeconds = Double.NaN;
    private int activeWindowIndex = -1;
    private Vec3 windowStartOffset = Vec3.ZERO;
    private double windowStartYaw;

    private record PreparedWindow(MotionWarp.Window spec, double[] arcProgress, double totalArcLength,
                                  boolean startsAtSceneBegin) {}

    public MotionWarpSolver(List<MotionWarp.Window> windows, BoneTrack.Pose initialWorldPose,
                            DoubleFunction<BoneTrack.Pose> authoredSampler) {
        this.initialWorldPose = initialWorldPose;
        this.lastOutputPos = initialWorldPose != null ? initialWorldPose.position() : null;
        var sorted = new ArrayList<>(windows == null ? List.<MotionWarp.Window>of() : windows);
        sorted.sort(Comparator.comparingDouble(MotionWarp.Window::startSeconds));
        this.windows = new ArrayList<>(sorted.size());
        for (MotionWarp.Window window : sorted) {
            double[] table = new double[ARC_SAMPLES + 1];
            double total = 0.0;
            if (authoredSampler != null) {
                Vec3 prev = authoredSampler.apply(window.startSeconds()).position();
                for (int i = 1; i <= ARC_SAMPLES; i++) {
                    double frac = (double) i / ARC_SAMPLES;
                    double t = window.startSeconds() + (window.endSeconds() - window.startSeconds()) * frac;
                    Vec3 cur = authoredSampler.apply(t).position();
                    Vec3 diff = window.axes().filter(cur.subtract(prev));
                    total += diff.length();
                    table[i] = total;
                    prev = cur;
                }
                if (total > EPSILON) {
                    for (int i = 1; i <= ARC_SAMPLES; i++) table[i] /= total;
                }
            }
            this.windows.add(new PreparedWindow(window, table, total, window.startSeconds() <= EPSILON));
        }
        if (initialWorldPose != null && authoredSampler != null && !this.windows.isEmpty()
                && this.windows.get(0).startsAtSceneBegin()
                && this.windows.get(0).spec().mode() == MotionWarp.Mode.HYBRID_APPROACH) {
            BoneTrack.Pose authStart = authoredSampler.apply(0.0);
            MotionWarp.Window first = this.windows.get(0).spec();
            carriedOffset = first.axes().filter(initialWorldPose.position().subtract(authStart.position()));
            if (first.warpYaw()) {
                carriedYaw = wrapDegrees(initialWorldPose.rotation().y - authStart.rotation().y);
            }
        }
    }

    public boolean hasWindows() {
        return !windows.isEmpty();
    }

    public MotionWarp.CollisionPolicy activeCollisionPolicy(double seconds) {
        for (PreparedWindow w : windows) {
            if (seconds >= w.spec().startSeconds() - EPSILON && seconds <= w.spec().endSeconds() + EPSILON) {
                return w.spec().collisionPolicy();
            }
        }
        return MotionWarp.CollisionPolicy.IGNORE;
    }

    /**
     * Solves the warped world-space root pose at {@code seconds}.
     *
     * @param seconds        current scene time in seconds
     * @param authoredSampler samples the unwarped world-space root pose at any timestamp {@code t}
     * @param targetLookup   resolves the live {@link MotionWarp.Target} by anchor id
     */
    public BoneTrack.Pose solve(double seconds, DoubleFunction<BoneTrack.Pose> authoredSampler,
                                Function<String, MotionWarp.Target> targetLookup) {
        BoneTrack.Pose authored = authoredSampler.apply(seconds);
        if (windows.isEmpty()) {
            lastOutputPos = authored.position();
            lastSolveSeconds = seconds;
            return authored;
        }

        double dtTicks = Double.isNaN(lastSolveSeconds) ? 1.0 : Math.max(1.0, Math.abs(seconds - lastSolveSeconds) * 20.0);

        // Advance any completed windows whose end time has passed so carriedOffset/carriedYaw stay continuous.
        for (int i = 0; i < windows.size(); i++) {
            PreparedWindow pw = windows.get(i);
            MotionWarp.Window w = pw.spec();
            if (seconds < w.startSeconds() - EPSILON) {
                break;
            }
            if (seconds <= w.endSeconds() + EPSILON) {
                if (activeWindowIndex != i) {
                    activeWindowIndex = i;
                    windowStartOffset = carriedOffset;
                    windowStartYaw = carriedYaw;
                }
                BoneTrack.Pose solved = evaluateWindow(pw, seconds, authored, authoredSampler, targetLookup);
                solved = applyStepLimit(solved, w.maxStepPerTick() * dtTicks);
                lastOutputPos = solved.position();
                lastSolveSeconds = seconds;
                if (seconds >= w.endSeconds() - EPSILON) {
                    carriedOffset = solved.position().subtract(authored.position());
                    carriedYaw = wrapDegrees(solved.rotation().y - authored.rotation().y);
                }
                return solved;
            } else if (i >= activeWindowIndex) {
                // Window finished between ticks: lock in its terminal offset cleanly.
                if (activeWindowIndex != i) {
                    activeWindowIndex = i;
                    windowStartOffset = carriedOffset;
                    windowStartYaw = carriedYaw;
                }
                BoneTrack.Pose authEnd = authoredSampler.apply(w.endSeconds());
                BoneTrack.Pose solvedEnd = evaluateWindow(pw, w.endSeconds(), authEnd, authoredSampler, targetLookup);
                carriedOffset = solvedEnd.position().subtract(authEnd.position());
                carriedYaw = wrapDegrees(solvedEnd.rotation().y - authEnd.rotation().y);
                activeWindowIndex = i + 1;
            }
        }

        Vec3 finalPos = authored.position().add(carriedOffset);
        Vec3 finalRot = authored.rotation().add(0.0, carriedYaw, 0.0);
        lastOutputPos = finalPos;
        lastSolveSeconds = seconds;
        return new BoneTrack.Pose(finalPos, finalRot, authored.scale());
    }

    private BoneTrack.Pose evaluateWindow(PreparedWindow pw, double seconds, BoneTrack.Pose authoredNow,
                                          DoubleFunction<BoneTrack.Pose> authoredSampler,
                                          Function<String, MotionWarp.Target> targetLookup) {
        MotionWarp.Window w = pw.spec();
        MotionWarp.Target target = targetLookup == null ? null : targetLookup.apply(w.targetAnchor());
        if (target == null) {
            return new BoneTrack.Pose(authoredNow.position().add(windowStartOffset),
                    authoredNow.rotation().add(0.0, windowStartYaw, 0.0), authoredNow.scale());
        }

        double rawT = Math.max(0.0, Math.min(1.0, (seconds - w.startSeconds()) / (w.endSeconds() - w.startSeconds())));
        double alpha = computeProgress(pw, rawT);

        BoneTrack.Pose authStart = authoredSampler.apply(w.startSeconds());
        BoneTrack.Pose authEnd = authoredSampler.apply(w.endSeconds());

        Vec3 endDeltaRaw = w.axes().filter(target.position().subtract(authEnd.position()));
        Vec3 endDelta = clampMagnitude(endDeltaRaw, w.maxDistance());

        Vec3 warpedPos;
        switch (w.mode()) {
            case SKEW_ADDITIVE -> {
                Vec3 offset = windowStartOffset.lerp(endDelta, alpha);
                warpedPos = authoredNow.position().add(offset);
            }
            case SCALE_ROOT_MOTION -> {
                Vec3 startPos = authStart.position().add(windowStartOffset);
                Vec3 endPos = authEnd.position().add(endDelta);
                Vec3 authDisp = w.axes().filter(authEnd.position().subtract(authStart.position()));
                Vec3 desiredDisp = w.axes().filter(endPos.subtract(startPos));
                Vec3 nowDisp = w.axes().filter(authoredNow.position().subtract(authStart.position()));
                double authLen = authDisp.length();
                if (authLen > 0.05) {
                    double desiredLen = desiredDisp.length();
                    double scale = clamp(desiredLen / authLen, w.minScale(), w.maxScale());
                    Vec3 scaledDisp = nowDisp.scale(scale);
                    Vec3 unwarpedOtherAxes = authoredNow.position().subtract(authStart.position()).subtract(nowDisp);
                    Vec3 baseScaled = startPos.add(scaledDisp).add(unwarpedOtherAxes);
                    Vec3 scaledEnd = startPos.add(authDisp.scale(scale));
                    Vec3 lateralResidual = w.axes().filter(endPos.subtract(scaledEnd));
                    warpedPos = baseScaled.add(lateralResidual.scale(alpha));
                } else {
                    Vec3 offset = windowStartOffset.lerp(endDelta, alpha);
                    warpedPos = authoredNow.position().add(offset);
                }
            }
            case HYBRID_APPROACH -> {
                // Starts seamlessly at actual startPos (zero start teleport), scales forward reach along authored
                // displacement curve to preserve lunge/jump velocity, and converges cleanly onto endPos at alpha=1.
                Vec3 startPos = authStart.position().add(windowStartOffset);
                Vec3 endPos = authEnd.position().add(endDelta);
                Vec3 authDisp = w.axes().filter(authEnd.position().subtract(authStart.position()));
                Vec3 nowDisp = w.axes().filter(authoredNow.position().subtract(authStart.position()));
                double authLen = authDisp.length();
                if (authLen > 0.05) {
                    Vec3 authDir = authDisp.scale(1.0 / authLen);
                    double forwardAuth = nowDisp.dot(authDir);
                    Vec3 lateralAuth = nowDisp.subtract(authDir.scale(forwardAuth));
                    Vec3 desiredDisp = w.axes().filter(endPos.subtract(startPos));
                    double desiredLen = desiredDisp.length();
                    double scale = clamp(desiredLen / authLen, w.minScale(), w.maxScale());
                    Vec3 desiredDir = desiredLen > EPSILON ? desiredDisp.scale(1.0 / desiredLen) : authDir;
                    // Rotate forward displacement toward target direction while preserving authored curve profile.
                    Vec3 shapedDisp = desiredDir.scale(forwardAuth * scale).add(lateralAuth);
                    Vec3 otherAxes = authoredNow.position().subtract(authStart.position()).subtract(nowDisp);
                    Vec3 candidate = startPos.add(shapedDisp).add(otherAxes);
                    // Distribute any clamped-scale remainder smoothly by alpha so alpha=1 hits exact target (within maxDistance).
                    Vec3 candidateEnd = startPos.add(desiredDir.scale(authLen * scale));
                    Vec3 residual = w.axes().filter(endPos.subtract(candidateEnd));
                    warpedPos = candidate.add(residual.scale(alpha));
                } else {
                    Vec3 offset = windowStartOffset.lerp(endDelta, alpha);
                    warpedPos = authoredNow.position().add(offset);
                }
            }
            default -> warpedPos = authoredNow.position().add(windowStartOffset.lerp(endDelta, alpha));
        }

        double yawOffset = windowStartYaw;
        if (w.warpYaw() && target.hasYaw()) {
            double endYawDelta = wrapDegrees(target.yaw() - authEnd.rotation().y);
            double deltaYaw = wrapDegrees(endYawDelta - windowStartYaw);
            yawOffset = windowStartYaw + deltaYaw * alpha;
        }
        return new BoneTrack.Pose(warpedPos, authoredNow.rotation().add(0.0, yawOffset, 0.0), authoredNow.scale());
    }

    private double computeProgress(PreparedWindow pw, double rawT) {
        MotionWarp.Window w = pw.spec();
        if (w.arcLengthWeighted() && pw.totalArcLength() > EPSILON) {
            double scaled = rawT * ARC_SAMPLES;
            int idx = Math.min(ARC_SAMPLES - 1, Math.max(0, (int) Math.floor(scaled)));
            double frac = scaled - idx;
            double a = pw.arcProgress()[idx];
            double b = pw.arcProgress()[idx + 1];
            return a + (b - a) * frac;
        }
        return w.easing().evaluate(rawT);
    }

    private BoneTrack.Pose applyStepLimit(BoneTrack.Pose pose, double maxStep) {
        if (lastOutputPos == null || !Double.isFinite(maxStep) || maxStep <= 0.0) return pose;
        Vec3 step = pose.position().subtract(lastOutputPos);
        double dist = step.length();
        if (dist <= maxStep || dist <= EPSILON) return pose;
        Vec3 clamped = lastOutputPos.add(step.scale(maxStep / dist));
        return new BoneTrack.Pose(clamped, pose.rotation(), pose.scale());
    }

    public static double wrapDegrees(double degrees) {
        double wrapped = (degrees + 180.0) % 360.0;
        if (wrapped < 0.0) wrapped += 360.0;
        return wrapped - 180.0;
    }

    private static Vec3 clampMagnitude(Vec3 vec, double maxLength) {
        double len = vec.length();
        if (len <= maxLength || len <= EPSILON) return vec;
        return vec.scale(maxLength / len);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
