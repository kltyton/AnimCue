package com.kltyton.interactiveanimation.api;

import java.util.Locale;
import java.util.Objects;

/** Configuration for smooth scene blend-in, blend-out, and crossfade transitions. */
public final class SceneBlend {
    private SceneBlend() {}

    public enum Curve {
        LINEAR,
        SMOOTHSTEP,
        CUBIC_IN_OUT,
        EASE_OUT_QUAD;

        public double evaluate(double raw) {
            double t = Math.max(0.0, Math.min(1.0, raw));
            return switch (this) {
                case LINEAR -> t;
                case SMOOTHSTEP -> t * t * (3.0 - 2.0 * t);
                case CUBIC_IN_OUT -> t < 0.5 ? 4.0 * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 3.0) / 2.0;
                case EASE_OUT_QUAD -> 1.0 - (1.0 - t) * (1.0 - t);
            };
        }

        public static Curve parse(String name) {
            if (name == null || name.isBlank()) return SMOOTHSTEP;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum OutMode {
        /** Blends back to native pose during the final blend-out window of the scene. */
        TAIL_FADE,
        /** Releases controls immediately on scene end while visually blending out over the tail duration. */
        POST_RELEASE;

        public static OutMode parse(String name) {
            if (name == null || name.isBlank()) return TAIL_FADE;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Phase(double seconds, Curve curve, boolean root, boolean bones, boolean camera) {
        public static final Phase NONE = new Phase(0.0, Curve.SMOOTHSTEP, true, true, true);

        public Phase {
            if (!Double.isFinite(seconds) || seconds < 0.0) {
                throw new IllegalArgumentException("Blend duration must be non-negative and finite");
            }
            Objects.requireNonNull(curve, "curve");
        }

        public boolean active() {
            return seconds > 1e-6;
        }

        public static Phase of(double seconds) {
            return new Phase(seconds, Curve.SMOOTHSTEP, true, true, true);
        }

        public static Phase of(double seconds, Curve curve) {
            return new Phase(seconds, curve, true, true, true);
        }
    }

    public record Config(Phase in, Phase out, OutMode outMode) {
        public static final Config NONE = new Config(Phase.NONE, Phase.NONE, OutMode.TAIL_FADE);

        public Config {
            Objects.requireNonNull(in, "in");
            Objects.requireNonNull(out, "out");
            Objects.requireNonNull(outMode, "outMode");
        }

        public boolean active() {
            return in.active() || out.active();
        }

        public static Config of(double inSeconds, double outSeconds) {
            return new Config(Phase.of(inSeconds), Phase.of(outSeconds), OutMode.POST_RELEASE);
        }

        public static Config of(double inSeconds, double outSeconds, Curve curve, OutMode outMode) {
            return new Config(Phase.of(inSeconds, curve), Phase.of(outSeconds, curve), outMode);
        }

        public static Config inOnly(double inSeconds, Curve curve) {
            return new Config(Phase.of(inSeconds, curve), Phase.NONE, OutMode.TAIL_FADE);
        }

        public static Config outOnly(double outSeconds, Curve curve, OutMode outMode) {
            return new Config(Phase.NONE, Phase.of(outSeconds, curve), outMode);
        }
    }
}
