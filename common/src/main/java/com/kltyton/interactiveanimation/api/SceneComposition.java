package com.kltyton.interactiveanimation.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Declarative scene composition DSL for sequences, parallel layered sub-scenes, and nested
 * child behaviors (A17).
 */
public final class SceneComposition {
    public enum Mode {
        /** Executes steps one after another; each step starts when the previous step finishes. */
        SEQUENCE,
        /** Executes all steps concurrently (each step may declare a delay and its own {@link SceneLayer.Config}). */
        PARALLEL,
        /** Runs the first step as the parent scene and triggers child steps relative to the parent timeline; cancelling parent cancels children. */
        NESTED
    }

    public record Step(String name,
                       SceneId sceneId,
                       SceneSubject subjectOverride,
                       Bindings bindingsOverride,
                       PlaybackOptions optionsOverride,
                       SceneLayer.Config layer,
                       double delaySeconds,
                       boolean cancelParentOnFailure) {
        public Step {
            Objects.requireNonNull(sceneId, "sceneId");
            name = (name == null || name.isBlank()) ? sceneId.toString() : name;
            layer = layer == null ? SceneLayer.Config.BASE : layer;
            if (!Double.isFinite(delaySeconds) || delaySeconds < 0.0) {
                throw new IllegalArgumentException("delaySeconds must be finite and >= 0");
            }
        }

        public static Step of(SceneId sceneId) {
            return new Step(sceneId.toString(), sceneId, null, null, null, SceneLayer.Config.BASE, 0.0, true);
        }

        public static Step layered(String name, SceneId sceneId, SceneLayer.Config layer, double delaySeconds) {
            return new Step(name, sceneId, null, null, null, layer, delaySeconds, false);
        }

        public Step withOptions(PlaybackOptions options) {
            return new Step(name, sceneId, subjectOverride, bindingsOverride, options, layer, delaySeconds, cancelParentOnFailure);
        }

        public Step withBindings(Bindings bindings) {
            return new Step(name, sceneId, subjectOverride, bindings, optionsOverride, layer, delaySeconds, cancelParentOnFailure);
        }

        public Step withSubject(SceneSubject subject) {
            return new Step(name, sceneId, subject, bindingsOverride, optionsOverride, layer, delaySeconds, cancelParentOnFailure);
        }

        public Step withDelay(double delay) {
            return new Step(name, sceneId, subjectOverride, bindingsOverride, optionsOverride, layer, delay, cancelParentOnFailure);
        }
    }

    public record Plan(Mode mode, List<Step> steps, boolean stopAllOnFailure) {
        public Plan {
            Objects.requireNonNull(mode, "mode");
            steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
            if (steps.isEmpty()) throw new IllegalArgumentException("SceneComposition plan must contain at least one step");
        }
    }

    /** Runtime handle for a running composite scene graph. */
    public interface Handle {
        enum Status { RUNNING, FINISHED, CANCELLED, FAILED }

        Status status();

        List<SceneHandle> activeHandles();

        int completedStepCount();

        int totalStepCount();

        void cancel();

        /**
         * Updates the local playback rate multiplier for this composite graph's delay timers and
         * all currently active child scenes (default unsupported for custom handles).
         */
        default void setPlaybackRate(double rate) {
            throw new UnsupportedOperationException("Dynamic playback rate is not supported by this composite handle");
        }

        /** Returns the local playback rate multiplier of this composite graph (default {@code 1.0}). */
        default double playbackRate() {
            return 1.0;
        }
    }

    private SceneComposition() {}

    public static Plan sequence(SceneId... scenes) {
        List<Step> steps = new ArrayList<>(scenes.length);
        for (SceneId id : scenes) steps.add(Step.of(id));
        return new Plan(Mode.SEQUENCE, steps, true);
    }

    public static Plan sequence(List<Step> steps, boolean stopAllOnFailure) {
        return new Plan(Mode.SEQUENCE, steps, stopAllOnFailure);
    }

    public static Plan parallel(List<Step> steps, boolean stopAllOnFailure) {
        return new Plan(Mode.PARALLEL, steps, stopAllOnFailure);
    }

    public static Plan nested(Step parent, List<Step> children) {
        List<Step> all = new ArrayList<>(1 + children.size());
        all.add(Objects.requireNonNull(parent, "parent"));
        all.addAll(Objects.requireNonNull(children, "children"));
        return new Plan(Mode.NESTED, all, true);
    }
}
