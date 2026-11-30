package com.kltyton.interactiveanimation.scene.blend;

import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import net.minecraft.world.phys.Vec3;

/** Evaluates scene blend-in, blend-out, and crossfade weights plus shortest-arc rotation blending. */
public final class BlendEvaluator {
    public record Weights(float root, float bones, float camera, float crossfadeProgress, PoseSnapshot outgoing) {
        public static final Weights FULL = new Weights(1.0F, 1.0F, 1.0F, 1.0F, null);

        public boolean isCrossfading() {
            return outgoing != null && crossfadeProgress < 0.9999F;
        }
    }

    private BlendEvaluator() {}

    public static Weights evaluate(SceneBlend.Config config, double seconds, double length,
                                   boolean blendingOutPostRelease, double postReleaseElapsed,
                                   double postReleaseDuration, SceneBlend.Curve postReleaseCurve,
                                   PoseSnapshot outgoing, double crossfadeElapsed,
                                   double crossfadeDuration, SceneBlend.Curve crossfadeCurve) {
        double wRoot = 1.0;
        double wBones = 1.0;
        double wCamera = 1.0;

        if (blendingOutPostRelease) {
            double alpha = postReleaseDuration <= 1e-6 ? 0.0
                    : 1.0 - (postReleaseCurve == null ? SceneBlend.Curve.SMOOTHSTEP : postReleaseCurve)
                    .evaluate(postReleaseElapsed / postReleaseDuration);
            SceneBlend.Phase outPhase = config != null ? config.out() : SceneBlend.Phase.NONE;
            wRoot = outPhase.root() ? alpha : 0.0;
            wBones = outPhase.bones() ? alpha : 0.0;
            wCamera = outPhase.camera() ? alpha : 0.0;
        } else if (config != null && config.active()) {
            SceneBlend.Phase in = config.in();
            if (in.active() && seconds < in.seconds()) {
                double inW = in.curve().evaluate(seconds / in.seconds());
                if (in.root()) wRoot *= inW;
                if (in.bones()) wBones *= inW;
                if (in.camera()) wCamera *= inW;
            }
            SceneBlend.Phase out = config.out();
            if (config.outMode() == SceneBlend.OutMode.TAIL_FADE && out.active() && length > 1e-6) {
                double remaining = Math.max(0.0, length - seconds);
                if (remaining < out.seconds()) {
                    double outW = out.curve().evaluate(remaining / out.seconds());
                    if (out.root()) wRoot *= outW;
                    if (out.bones()) wBones *= outW;
                    if (out.camera()) wCamera *= outW;
                }
            }
        }

        float crossfade = 1.0F;
        PoseSnapshot effectiveOutgoing = null;
        if (outgoing != null && crossfadeDuration > 1e-6 && crossfadeElapsed < crossfadeDuration) {
            SceneBlend.Curve curve = crossfadeCurve == null ? SceneBlend.Curve.SMOOTHSTEP : crossfadeCurve;
            crossfade = (float) curve.evaluate(crossfadeElapsed / crossfadeDuration);
            effectiveOutgoing = outgoing;
        }

        return new Weights((float) clamp01(wRoot), (float) clamp01(wBones), (float) clamp01(wCamera),
                crossfade, effectiveOutgoing);
    }

    public static float lerpAngleRad(float from, float to, float weight) {
        if (weight >= 0.9999F) return to;
        if (weight <= 0.0001F) return from;
        double diff = ((to - from + Math.PI) % (Math.PI * 2.0));
        if (diff < 0.0) diff += Math.PI * 2.0;
        diff -= Math.PI;
        return (float) (from + diff * weight);
    }

    public static double lerpAngleDeg(double from, double to, double weight) {
        if (weight >= 0.9999) return to;
        if (weight <= 0.0001) return from;
        double diff = ((to - from + 180.0) % 360.0);
        if (diff < 0.0) diff += 360.0;
        diff -= 180.0;
        return from + diff * weight;
    }

    public static float lerp(float a, float b, float t) {
        if (t >= 0.9999F) return b;
        if (t <= 0.0001F) return a;
        return a + (b - a) * t;
    }

    public static Vec3 lerpVec(Vec3 a, Vec3 b, double t) {
        if (t >= 0.9999) return b;
        if (t <= 0.0001) return a;
        return a.lerp(b, t);
    }

    public static BoneTrack.Pose crossfadePose(BoneTrack.Pose outgoing, BoneTrack.Pose incoming, double alpha) {
        if (outgoing == null || alpha >= 0.9999) return incoming;
        if (alpha <= 0.0001) return outgoing;
        return new BoneTrack.Pose(
                outgoing.position().lerp(incoming.position(), alpha),
                new Vec3(
                        lerpAngleDeg(outgoing.rotation().x, incoming.rotation().x, alpha),
                        lerpAngleDeg(outgoing.rotation().y, incoming.rotation().y, alpha),
                        lerpAngleDeg(outgoing.rotation().z, incoming.rotation().z, alpha)),
                outgoing.scale().lerp(incoming.scale(), alpha));
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
