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
 * Anchor-aligned root Motion Warping solver with multi-sync-point spline segmentation
 * and optional slope-pitch alignment.
 */
public final class MotionWarpSolver {
    private static final int ARC_SAMPLES = 32;
    private static final double EPSILON = 1e-5;

    private final List<PreparedSegment> segments;
    private Vec3 carriedOffset = Vec3.ZERO;
    private double carriedYaw;
    private double carriedPitch;
    private Vec3 lastOutputPos;
    private double lastSolveSeconds = Double.NaN;
    private int activeSegmentIndex = -1;
    private Vec3 segmentStartOffset = Vec3.ZERO;
    private double segmentStartYaw;
    private double segmentStartPitch;

    private record PreparedSegment(MotionWarp.Window parent, double startSeconds, double endSeconds,
                                   String targetAnchor, Vec3 extraOffset, boolean alignYaw, boolean alignPitchToSlope,
                                   double[] arcProgress, double totalArcLength, boolean startsAtSceneBegin) {}

    public MotionWarpSolver(List<MotionWarp.Window> windows, BoneTrack.Pose initialWorldPose,
                            DoubleFunction<BoneTrack.Pose> authoredSampler) {
        this.lastOutputPos = initialWorldPose != null ? initialWorldPose.position() : null;
        var sorted = new ArrayList<>(windows == null ? List.<MotionWarp.Window>of() : windows);
        sorted.sort(Comparator.comparingDouble(MotionWarp.Window::startSeconds));
        this.segments = new ArrayList<>();

        for (MotionWarp.Window window : sorted) {
            expandWindow(window, authoredSampler);
        }

        if (initialWorldPose != null && authoredSampler != null && !this.segments.isEmpty()
                && this.segments.get(0).startsAtSceneBegin()
                && this.segments.get(0).parent().mode() == MotionWarp.Mode.HYBRID_APPROACH) {
            BoneTrack.Pose authStart = authoredSampler.apply(0.0);
            PreparedSegment first = this.segments.get(0);
            carriedOffset = first.parent().axes().filter(initialWorldPose.position().subtract(authStart.position()));
            if (first.alignYaw()) {
                carriedYaw = wrapDegrees(initialWorldPose.rotation().y - authStart.rotation().y);
            }
        }
    }

    private void expandWindow(MotionWarp.Window window, DoubleFunction<BoneTrack.Pose> authoredSampler) {
        if (window.syncPoints().isEmpty()) {
            segments.add(prepareSegment(window, window.startSeconds(), window.endSeconds(),
                    window.targetAnchor(), Vec3.ZERO, window.warpYaw(), window.alignToSlope(), authoredSampler));
            return;
        }
        var points = new ArrayList<>(window.syncPoints());
        points.sort(Comparator.comparingDouble(MotionWarp.SyncPoint::timeSeconds));
        double cursor = window.startSeconds();
        for (MotionWarp.SyncPoint sp : points) {
            if (sp.timeSeconds() <= cursor + EPSILON) continue;
            if (sp.timeSeconds() > window.endSeconds() + EPSILON) break;
            segments.add(prepareSegment(window, cursor, sp.timeSeconds(),
                    sp.targetAnchor(), sp.offset(),
                    window.warpYaw() && sp.alignYaw(),
                    window.alignToSlope() || sp.alignPitchToSlope(),
                    authoredSampler));
            cursor = sp.timeSeconds();
        }
        if (window.endSeconds() - cursor > EPSILON) {
            segments.add(prepareSegment(window, cursor, window.endSeconds(),
                    window.targetAnchor(), Vec3.ZERO, window.warpYaw(), window.alignToSlope(), authoredSampler));
        }
    }

    private static PreparedSegment prepareSegment(MotionWarp.Window parent, double start, double end,
                                                  String anchor, Vec3 extraOffset, boolean alignYaw,
                                                  boolean alignPitch, DoubleFunction<BoneTrack.Pose> authoredSampler) {
        double[] table = new double[ARC_SAMPLES + 1];
        double total = 0.0;
        if (authoredSampler != null) {
            Vec3 prev = authoredSampler.apply(start).position();
            for (int i = 1; i <= ARC_SAMPLES; i++) {
                double frac = (double) i / ARC_SAMPLES;
                double t = start + (end - start) * frac;
                Vec3 cur = authoredSampler.apply(t).position();
                Vec3 diff = parent.axes().filter(cur.subtract(prev));
                total += diff.length();
                table[i] = total;
                prev = cur;
            }
            if (total > EPSILON) {
                for (int i = 1; i <= ARC_SAMPLES; i++) table[i] /= total;
            }
        }
        return new PreparedSegment(parent, start, end, anchor, extraOffset == null ? Vec3.ZERO : extraOffset,
                alignYaw, alignPitch, table, total, start <= EPSILON);
    }

    public boolean hasWindows() {
        return !segments.isEmpty();
    }

    public int segmentCount() {
        return segments.size();
    }

    public MotionWarp.CollisionPolicy activeCollisionPolicy(double seconds) {
        for (PreparedSegment s : segments) {
            if (seconds >= s.startSeconds() - EPSILON && seconds <= s.endSeconds() + EPSILON) {
                return s.parent().collisionPolicy();
            }
        }
        return MotionWarp.CollisionPolicy.IGNORE;
    }

    public BoneTrack.Pose solve(double seconds, DoubleFunction<BoneTrack.Pose> authoredSampler,
                                Function<String, MotionWarp.Target> targetLookup) {
        BoneTrack.Pose authored = authoredSampler.apply(seconds);
        if (segments.isEmpty()) {
            lastOutputPos = authored.position();
            lastSolveSeconds = seconds;
            return authored;
        }

        double dtTicks = Double.isNaN(lastSolveSeconds)
                ? Math.max(1.0, seconds * 20.0)
                : Math.max(1.0, Math.abs(seconds - lastSolveSeconds) * 20.0);

        for (int i = 0; i < segments.size(); i++) {
            PreparedSegment seg = segments.get(i);
            if (seconds < seg.startSeconds() - EPSILON) {
                break;
            }
            if (seconds <= seg.endSeconds() + EPSILON) {
                if (activeSegmentIndex != i) {
                    activeSegmentIndex = i;
                    segmentStartOffset = carriedOffset;
                    segmentStartYaw = carriedYaw;
                    segmentStartPitch = carriedPitch;
                }
                BoneTrack.Pose solved = evaluateSegment(seg, seconds, authored, authoredSampler, targetLookup);
                solved = applyStepLimit(solved, seg.parent().maxStepPerTick() * dtTicks);
                lastOutputPos = solved.position();
                lastSolveSeconds = seconds;
                if (seconds >= seg.endSeconds() - EPSILON) {
                    carriedOffset = solved.position().subtract(authored.position());
                    carriedYaw = wrapDegrees(solved.rotation().y - authored.rotation().y);
                    carriedPitch = wrapDegrees(solved.rotation().x - authored.rotation().x);
                }
                return solved;
            } else if (i >= activeSegmentIndex) {
                if (activeSegmentIndex != i) {
                    activeSegmentIndex = i;
                    segmentStartOffset = carriedOffset;
                    segmentStartYaw = carriedYaw;
                    segmentStartPitch = carriedPitch;
                }
                BoneTrack.Pose authEnd = authoredSampler.apply(seg.endSeconds());
                BoneTrack.Pose solvedEnd = evaluateSegment(seg, seg.endSeconds(), authEnd, authoredSampler, targetLookup);
                carriedOffset = solvedEnd.position().subtract(authEnd.position());
                carriedYaw = wrapDegrees(solvedEnd.rotation().y - authEnd.rotation().y);
                carriedPitch = wrapDegrees(solvedEnd.rotation().x - authEnd.rotation().x);
                activeSegmentIndex = i + 1;
            }
        }

        Vec3 finalPos = authored.position().add(carriedOffset);
        Vec3 finalRot = authored.rotation().add(carriedPitch, carriedYaw, 0.0);
        lastOutputPos = finalPos;
        lastSolveSeconds = seconds;
        return new BoneTrack.Pose(finalPos, finalRot, authored.scale());
    }

    private BoneTrack.Pose evaluateSegment(PreparedSegment seg, double seconds, BoneTrack.Pose authoredNow,
                                           DoubleFunction<BoneTrack.Pose> authoredSampler,
                                           Function<String, MotionWarp.Target> targetLookup) {
        MotionWarp.Window w = seg.parent();
        MotionWarp.Target target = targetLookup == null ? null : targetLookup.apply(seg.targetAnchor());
        if (target == null) {
            return new BoneTrack.Pose(authoredNow.position().add(segmentStartOffset),
                    authoredNow.rotation().add(segmentStartPitch, segmentStartYaw, 0.0), authoredNow.scale());
        }

        double span = Math.max(EPSILON, seg.endSeconds() - seg.startSeconds());
        double rawT = Math.max(0.0, Math.min(1.0, (seconds - seg.startSeconds()) / span));
        double alpha = computeProgress(seg, rawT);

        BoneTrack.Pose authStart = authoredSampler.apply(seg.startSeconds());
        BoneTrack.Pose authEnd = authoredSampler.apply(seg.endSeconds());
        Vec3 desiredWorldTarget = target.position().add(seg.extraOffset());

        Vec3 endDeltaRaw = w.axes().filter(desiredWorldTarget.subtract(authEnd.position()));
        Vec3 endDelta = clampMagnitude(endDeltaRaw, w.maxDistance());

        Vec3 warpedPos;
        switch (w.mode()) {
            case SKEW_ADDITIVE -> {
                Vec3 offset = segmentStartOffset.lerp(endDelta, alpha);
                warpedPos = authoredNow.position().add(offset);
            }
            case SCALE_ROOT_MOTION -> {
                Vec3 startPos = authStart.position().add(segmentStartOffset);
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
                    warpedPos = authoredNow.position().add(segmentStartOffset.lerp(endDelta, alpha));
                }
            }
            case HYBRID_APPROACH -> {
                Vec3 startPos = authStart.position().add(segmentStartOffset);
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
                    Vec3 shapedDisp = desiredDir.scale(forwardAuth * scale).add(lateralAuth);
                    Vec3 otherAxes = authoredNow.position().subtract(authStart.position()).subtract(nowDisp);
                    Vec3 candidate = startPos.add(shapedDisp).add(otherAxes);
                    Vec3 candidateEnd = startPos.add(desiredDir.scale(authLen * scale));
                    Vec3 residual = w.axes().filter(endPos.subtract(candidateEnd));
                    warpedPos = candidate.add(residual.scale(alpha));
                } else {
                    warpedPos = authoredNow.position().add(segmentStartOffset.lerp(endDelta, alpha));
                }
            }
            default -> warpedPos = authoredNow.position().add(segmentStartOffset.lerp(endDelta, alpha));
        }

        double yawOffset = segmentStartYaw;
        if (seg.alignYaw() && target.hasYaw()) {
            double endYawDelta = wrapDegrees(target.yaw() - authEnd.rotation().y);
            double deltaYaw = wrapDegrees(endYawDelta - segmentStartYaw);
            yawOffset = segmentStartYaw + deltaYaw * alpha;
        }
        double pitchOffset = segmentStartPitch;
        if (seg.alignPitchToSlope() && target.hasPitch()) {
            double endPitchDelta = clamp(wrapDegrees(target.pitch() - authEnd.rotation().x), -45.0, 45.0);
            double deltaPitch = wrapDegrees(endPitchDelta - segmentStartPitch);
            pitchOffset = segmentStartPitch + deltaPitch * alpha;
        }
        return new BoneTrack.Pose(warpedPos, authoredNow.rotation().add(pitchOffset, yawOffset, 0.0), authoredNow.scale());
    }

    private double computeProgress(PreparedSegment seg, double rawT) {
        MotionWarp.Window w = seg.parent();
        if (w.arcLengthWeighted() && seg.totalArcLength() > EPSILON) {
            double scaled = rawT * ARC_SAMPLES;
            int idx = Math.min(ARC_SAMPLES - 1, Math.max(0, (int) Math.floor(scaled)));
            double frac = scaled - idx;
            double a = seg.arcProgress()[idx];
            double b = seg.arcProgress()[idx + 1];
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
