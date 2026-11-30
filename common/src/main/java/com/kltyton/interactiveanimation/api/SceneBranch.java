package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import java.util.Locale;
import java.util.Objects;

/** Declarative and imperative runtime scene branching specifications. */
public final class SceneBranch {
    private SceneBranch() {}

    public enum Trigger {
        /** Evaluated when the named timeline marker fires. */
        MARKER,
        /** Evaluated each tick while playback time lies inside [startSeconds, endSeconds]. */
        WINDOW,
        /** Evaluated when the current scene reaches its end, chaining seamlessly into the next scene. */
        END;

        public static Trigger parse(String name) {
            if (name == null || name.isBlank()) return WINDOW;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Rule(String id, Trigger trigger, String marker, double startSeconds, double endSeconds,
                       String conditionKey, String targetAnimation, double blendSeconds, int priority,
                       boolean inheritBindings, boolean inheritWarpTargets) {
        public Rule {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Branch rule id must not be blank");
            Objects.requireNonNull(trigger, "trigger");
            if (trigger == Trigger.MARKER && (marker == null || marker.isBlank())) {
                throw new IllegalArgumentException("Marker branch requires a non-blank marker name");
            }
            if (trigger == Trigger.WINDOW && (!Double.isFinite(startSeconds) || !Double.isFinite(endSeconds)
                    || startSeconds < 0.0 || endSeconds < startSeconds)) {
                throw new IllegalArgumentException("Invalid branch window [" + startSeconds + ", " + endSeconds + "]");
            }
            if (conditionKey == null || conditionKey.isBlank()) {
                throw new IllegalArgumentException("Branch conditionKey must not be blank");
            }
            if (targetAnimation == null || targetAnimation.isBlank()) {
                throw new IllegalArgumentException("Branch targetAnimation must not be blank");
            }
            if (!Double.isFinite(blendSeconds) || blendSeconds < 0.0) {
                throw new IllegalArgumentException("Branch blendSeconds must be >= 0");
            }
        }

        public SceneId resolveTarget(SceneId currentScene) {
            int hash = targetAnimation.indexOf('#');
            if (hash > 0 && hash < targetAnimation.length() - 1) {
                return new SceneId(targetAnimation.substring(0, hash), targetAnimation.substring(hash + 1));
            }
            return new SceneId(currentScene.file(), targetAnimation);
        }
    }

    public record Transition(double blendSeconds, SceneBlend.Curve curve, double startAtSeconds,
                             boolean inheritBindings, boolean inheritWarpTargets,
                             Runnable playNextPrimary, Runnable stopNextPrimary) {
        public static final Transition IMMEDIATE = new Transition(0.0, SceneBlend.Curve.SMOOTHSTEP, 0.0,
                true, true, null, null);

        public Transition {
            if (!Double.isFinite(blendSeconds) || blendSeconds < 0.0) {
                throw new IllegalArgumentException("blendSeconds must be >= 0");
            }
            Objects.requireNonNull(curve, "curve");
            if (!Double.isFinite(startAtSeconds) || startAtSeconds < 0.0) {
                throw new IllegalArgumentException("startAtSeconds must be >= 0");
            }
        }

        public static Transition crossfade(double blendSeconds) {
            return new Transition(blendSeconds, SceneBlend.Curve.SMOOTHSTEP, 0.0, true, true, null, null);
        }

        public Transition curve(SceneBlend.Curve nextCurve) {
            return new Transition(blendSeconds, nextCurve, startAtSeconds, inheritBindings, inheritWarpTargets,
                    playNextPrimary, stopNextPrimary);
        }

        public Transition startAt(double seconds) {
            return new Transition(blendSeconds, curve, seconds, inheritBindings, inheritWarpTargets,
                    playNextPrimary, stopNextPrimary);
        }

        public Transition primaryCallbacks(Runnable play, Runnable stop) {
            return new Transition(blendSeconds, curve, startAtSeconds, inheritBindings, inheritWarpTargets, play, stop);
        }
    }

    public record Context(SceneHandle playback, SceneId currentScene, double seconds, String marker,
                          MolangContext molang) {
        public Context(SceneHandle playback, SceneId currentScene, double seconds, String marker) {
            this(playback, currentScene, seconds, marker, MolangContext.atTime(seconds));
        }

        public Context {
            molang = molang == null ? MolangContext.atTime(seconds) : molang;
        }
    }

    public record Event(SceneHandle playback, SceneId fromScene, SceneId toScene, String branchId, double blendSeconds) {}

    @FunctionalInterface
    public interface SubjectSwitcher {
        /** Optional hook invoked on branch switch to start/stop a native primary animation controller. */
        Runnable onBranch(SceneId nextScene, Transition transition);
    }
}
