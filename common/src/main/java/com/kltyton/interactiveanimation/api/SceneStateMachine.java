package com.kltyton.interactiveanimation.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Full scene state machine specification supporting looping states, QTE / input windows,
 * conditional transitions, and push/pop interrupt sub-state stacks.
 */
public final class SceneStateMachine {
    private SceneStateMachine() {}

    public enum PlaybackMode {
        ONCE,
        LOOPING;

        public static PlaybackMode parse(String name) {
            if (name == null || name.isBlank()) return ONCE;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum QteMode {
        /** Succeeds on first press inside the active window. */
        SINGLE_PRESS,
        /** Succeeds once cumulative held duration inside the window reaches targetValue seconds. */
        HOLD_DURATION,
        /** Succeeds once press/mash count inside the window reaches targetValue presses. */
        MASH_COUNT;

        public static QteMode parse(String name) {
            if (name == null || name.isBlank()) return SINGLE_PRESS;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum TransitionTrigger {
        ON_MARKER,
        ON_WINDOW,
        ON_END,
        ON_TIMEOUT,
        ON_CONDITION,
        ON_QTE_SUCCESS,
        ON_QTE_FAIL;

        public static TransitionTrigger parse(String name) {
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record QteWindow(String id, String inputKey, QteMode mode, double startSeconds, double endSeconds,
                            double targetValue, String successState, String failState,
                            double crossfadeSeconds, SceneBlend.Curve curve) {
        public QteWindow {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("QTE window id must not be blank");
            if (inputKey == null || inputKey.isBlank()) throw new IllegalArgumentException("QTE inputKey must not be blank");
            Objects.requireNonNull(mode, "mode");
            if (!Double.isFinite(startSeconds) || !Double.isFinite(endSeconds) || startSeconds < 0.0 || endSeconds <= startSeconds) {
                throw new IllegalArgumentException("Invalid QTE window [" + startSeconds + ", " + endSeconds + "]");
            }
            if (!Double.isFinite(targetValue) || targetValue <= 0.0) {
                throw new IllegalArgumentException("QTE targetValue must be > 0");
            }
            if (!Double.isFinite(crossfadeSeconds) || crossfadeSeconds < 0.0) {
                throw new IllegalArgumentException("Invalid crossfadeSeconds");
            }
            curve = curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve;
        }
    }

    public record Transition(TransitionTrigger trigger, String marker, double startSeconds, double endSeconds,
                             String conditionKey, String targetState, double crossfadeSeconds,
                             SceneBlend.Curve curve, boolean pushStack, boolean popStack) {
        public Transition {
            Objects.requireNonNull(trigger, "trigger");
            if (!popStack && (targetState == null || targetState.isBlank())) {
                throw new IllegalArgumentException("Transition targetState must not be blank unless popStack=true");
            }
            if (!Double.isFinite(crossfadeSeconds) || crossfadeSeconds < 0.0) {
                throw new IllegalArgumentException("Invalid crossfadeSeconds");
            }
            curve = curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve;
        }
    }

    public record StateNode(String name, SceneId scene, PlaybackMode playbackMode, int maxLoops,
                            double maxDurationSeconds, List<QteWindow> qteWindows, List<Transition> transitions) {
        public StateNode {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("State name must not be blank");
            Objects.requireNonNull(scene, "scene");
            playbackMode = playbackMode == null ? PlaybackMode.ONCE : playbackMode;
            maxLoops = Math.max(0, maxLoops);
            maxDurationSeconds = Math.max(0.0, maxDurationSeconds);
            qteWindows = List.copyOf(qteWindows == null ? List.of() : qteWindows);
            transitions = List.copyOf(transitions == null ? List.of() : transitions);
        }
    }

    public record Definition(String initialState, Map<String, StateNode> states) {
        public Definition {
            if (initialState == null || initialState.isBlank()) {
                throw new IllegalArgumentException("initialState must not be blank");
            }
            Objects.requireNonNull(states, "states");
            var copy = new LinkedHashMap<String, StateNode>(states);
            if (!copy.containsKey(initialState)) {
                throw new IllegalArgumentException("initialState '" + initialState + "' not found in states");
            }
            states = Map.copyOf(copy);
        }

        public StateNode state(String name) {
            return states.get(name);
        }
    }

    public record QteEvent(SceneHandle playback, String stateName, String qteId, String inputKey,
                           boolean succeeded, double progress, double targetValue) {}
}
