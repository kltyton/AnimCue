package com.kltyton.interactiveanimation.scene.fsm;

import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Deterministic server-authoritative runtime for {@link SceneStateMachine.Definition}.
 * Supports looping states, push/pop interrupt sub-states, and QTE press/mash/hold evaluation.
 */
public final class SceneStateMachineRuntime {
    public static final int MAX_STACK_DEPTH = 8;

    public enum ActionType {
        CONTINUE,
        LOOP_RESTART,
        TRANSITION,
        FINISH
    }

    public record StepDecision(ActionType action, SceneStateMachine.StateNode targetState,
                               double crossfadeSeconds, SceneBlend.Curve curve,
                               double resumeSeconds, SceneStateMachine.QteWindow resolvedQte,
                               boolean qteSucceeded) {
        public static final StepDecision CONTINUE = new StepDecision(ActionType.CONTINUE, null, 0.0, SceneBlend.Curve.SMOOTHSTEP, 0.0, null, false);
        public static final StepDecision LOOP_RESTART = new StepDecision(ActionType.LOOP_RESTART, null, 0.0, SceneBlend.Curve.SMOOTHSTEP, 0.0, null, false);
        public static final StepDecision FINISH = new StepDecision(ActionType.FINISH, null, 0.0, SceneBlend.Curve.SMOOTHSTEP, 0.0, null, false);
    }

    private record StackFrame(String stateName, double savedSeconds, int savedLoops, double savedElapsed) {}

    private static final class QteProgress {
        int presses;
        double holdSeconds;
        boolean holding;
        boolean resolved;
        boolean succeeded;
    }

    private final SceneStateMachine.Definition definition;
    private final Deque<StackFrame> stack = new ArrayDeque<>();
    private final Map<String, QteProgress> qteStates = new HashMap<>();
    private SceneStateMachine.StateNode current;
    private int loopCount;
    private double stateElapsedSeconds;
    private double clipSeconds;

    public SceneStateMachineRuntime(SceneStateMachine.Definition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
        this.current = definition.state(definition.initialState());
    }

    public SceneStateMachine.StateNode currentState() {
        return current;
    }

    public int loopCount() {
        return loopCount;
    }

    public double stateElapsedSeconds() {
        return stateElapsedSeconds;
    }

    public int stackDepth() {
        return stack.size();
    }

    public double qteProgress(String qteId) {
        QteProgress p = qteStates.get(qteId);
        if (p == null) return 0.0;
        return Math.max(p.presses, p.holdSeconds);
    }

    /** Processes an authoritative client QTE input event inside the active state. */
    public StepDecision onClientInput(String inputKey, SceneClientPacket.InputAction action, double currentClipSeconds) {
        this.clipSeconds = currentClipSeconds;
        if (inputKey == null || current.qteWindows().isEmpty()) return StepDecision.CONTINUE;
        for (SceneStateMachine.QteWindow qte : current.qteWindows()) {
            if (!inputKey.equals(qte.inputKey())) continue;
            if (currentClipSeconds < qte.startSeconds() - 1e-4 || currentClipSeconds > qte.endSeconds() + 1e-4) continue;
            QteProgress progress = qteStates.computeIfAbsent(qte.id(), ignored -> new QteProgress());
            if (progress.resolved) continue;

            switch (qte.mode()) {
                case SINGLE_PRESS -> {
                    if (action == SceneClientPacket.InputAction.PRESS || action == SceneClientPacket.InputAction.MASH) {
                        progress.presses++;
                        if (progress.presses >= qte.targetValue()) {
                            return resolveQte(qte, progress, true);
                        }
                    }
                }
                case MASH_COUNT -> {
                    if (action == SceneClientPacket.InputAction.PRESS || action == SceneClientPacket.InputAction.MASH) {
                        progress.presses++;
                        if (progress.presses >= qte.targetValue()) {
                            return resolveQte(qte, progress, true);
                        }
                    }
                }
                case HOLD_DURATION -> {
                    if (action == SceneClientPacket.InputAction.PRESS || action == SceneClientPacket.InputAction.HOLD) {
                        progress.holding = true;
                    } else if (action == SceneClientPacket.InputAction.RELEASE) {
                        progress.holding = false;
                    }
                }
            }
        }
        return StepDecision.CONTINUE;
    }

    /** Evaluates per-tick hold QTE timers, expired QTE windows, timeouts, and condition/window transitions. */
    public StepDecision tick(double deltaSeconds, double currentClipSeconds,
                             SceneBranch.Context branchContext,
                             Map<String, Predicate<SceneBranch.Context>> conditions) {
        this.clipSeconds = currentClipSeconds;
        this.stateElapsedSeconds += Math.max(0.0, deltaSeconds);

        // 1. Advance HOLD_DURATION QTEs and detect QTE window expirations.
        for (SceneStateMachine.QteWindow qte : current.qteWindows()) {
            QteProgress progress = qteStates.computeIfAbsent(qte.id(), ignored -> new QteProgress());
            if (progress.resolved) continue;
            if (qte.mode() == SceneStateMachine.QteMode.HOLD_DURATION && progress.holding
                    && currentClipSeconds >= qte.startSeconds() - 1e-4
                    && currentClipSeconds <= qte.endSeconds() + 1e-4) {
                progress.holdSeconds += Math.max(0.0, deltaSeconds);
                if (progress.holdSeconds >= qte.targetValue()) {
                    return resolveQte(qte, progress, true);
                }
            }
            if (currentClipSeconds > qte.endSeconds() + 1e-4) {
                return resolveQte(qte, progress, false);
            }
        }

        // 2. Check maxDurationSeconds timeout.
        if (current.maxDurationSeconds() > 0.0 && stateElapsedSeconds >= current.maxDurationSeconds() - 1e-5) {
            StepDecision timeoutDecision = matchTransition(SceneStateMachine.TransitionTrigger.ON_TIMEOUT, null,
                    currentClipSeconds, branchContext, conditions);
            if (timeoutDecision != null) return timeoutDecision;
        }

        // 3. Check active window & continuous condition transitions.
        StepDecision condDecision = matchTransition(SceneStateMachine.TransitionTrigger.ON_CONDITION, null,
                currentClipSeconds, branchContext, conditions);
        if (condDecision != null) return condDecision;

        StepDecision winDecision = matchTransition(SceneStateMachine.TransitionTrigger.ON_WINDOW, null,
                currentClipSeconds, branchContext, conditions);
        if (winDecision != null) return winDecision;

        return StepDecision.CONTINUE;
    }

    public StepDecision onMarker(String marker, double currentClipSeconds,
                                 SceneBranch.Context branchContext,
                                 Map<String, Predicate<SceneBranch.Context>> conditions) {
        this.clipSeconds = currentClipSeconds;
        StepDecision decision = matchTransition(SceneStateMachine.TransitionTrigger.ON_MARKER, marker,
                currentClipSeconds, branchContext, conditions);
        return decision == null ? StepDecision.CONTINUE : decision;
    }

    public StepDecision onClipEnd(double currentClipSeconds,
                                  SceneBranch.Context branchContext,
                                  Map<String, Predicate<SceneBranch.Context>> conditions) {
        this.clipSeconds = currentClipSeconds;
        // Resolve any still-open QTE windows as failed when clip finishes.
        for (SceneStateMachine.QteWindow qte : current.qteWindows()) {
            QteProgress progress = qteStates.computeIfAbsent(qte.id(), ignored -> new QteProgress());
            if (!progress.resolved) {
                StepDecision d = resolveQte(qte, progress, false);
                if (d.action() != ActionType.CONTINUE) return d;
            }
        }

        StepDecision endDecision = matchTransition(SceneStateMachine.TransitionTrigger.ON_END, null,
                currentClipSeconds, branchContext, conditions);
        if (endDecision != null) return endDecision;

        if (current.playbackMode() == SceneStateMachine.PlaybackMode.LOOPING) {
            loopCount++;
            boolean limitReached = (current.maxLoops() > 0 && loopCount >= current.maxLoops())
                    || (current.maxDurationSeconds() > 0.0 && stateElapsedSeconds >= current.maxDurationSeconds() - 1e-5);
            if (!limitReached) {
                qteStates.clear();
                return StepDecision.LOOP_RESTART;
            }
            StepDecision timeoutDecision = matchTransition(SceneStateMachine.TransitionTrigger.ON_TIMEOUT, null,
                    currentClipSeconds, branchContext, conditions);
            if (timeoutDecision != null) return timeoutDecision;
        }

        // If inside a pushed interrupt sub-state with no explicit ON_END transition, pop back automatically.
        if (!stack.isEmpty()) {
            return popToSavedState(0.15, SceneBlend.Curve.SMOOTHSTEP);
        }
        return StepDecision.FINISH;
    }

    /** Imperatively pushes an interrupt sub-state onto the stack and transitions to it immediately. */
    public StepDecision pushInterruptState(String stateName, double crossfadeSeconds, SceneBlend.Curve curve) {
        SceneStateMachine.StateNode target = definition.state(stateName);
        if (target == null) throw new IllegalArgumentException("Unknown state: " + stateName);
        if (stack.size() >= MAX_STACK_DEPTH) {
            throw new IllegalStateException("State machine stack overflow (max " + MAX_STACK_DEPTH + ")");
        }
        stack.push(new StackFrame(current.name(), clipSeconds, loopCount, stateElapsedSeconds));
        enterState(target, 0.0, 0, 0.0);
        return new StepDecision(ActionType.TRANSITION, target, crossfadeSeconds,
                curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve, 0.0, null, false);
    }

    private StepDecision resolveQte(SceneStateMachine.QteWindow qte, QteProgress progress, boolean succeeded) {
        progress.resolved = true;
        progress.succeeded = succeeded;
        String targetName = succeeded ? qte.successState() : qte.failState();
        if (targetName != null && !targetName.isBlank()) {
            SceneStateMachine.StateNode next = definition.state(targetName);
            if (next != null) {
                enterState(next, 0.0, 0, 0.0);
                return new StepDecision(ActionType.TRANSITION, next, qte.crossfadeSeconds(), qte.curve(),
                        0.0, qte, succeeded);
            }
        }
        SceneStateMachine.TransitionTrigger trigger = succeeded
                ? SceneStateMachine.TransitionTrigger.ON_QTE_SUCCESS
                : SceneStateMachine.TransitionTrigger.ON_QTE_FAIL;
        for (SceneStateMachine.Transition tr : current.transitions()) {
            if (tr.trigger() != trigger) continue;
            if (tr.marker() != null && !tr.marker().isBlank() && !tr.marker().equals(qte.id())) continue;
            StepDecision d = executeTransition(tr, qte, succeeded);
            if (d != null) return d;
        }
        return StepDecision.CONTINUE;
    }

    private StepDecision matchTransition(SceneStateMachine.TransitionTrigger trigger, String marker,
                                         double seconds, SceneBranch.Context context,
                                         Map<String, Predicate<SceneBranch.Context>> conditions) {
        for (SceneStateMachine.Transition tr : current.transitions()) {
            if (tr.trigger() != trigger) continue;
            if (trigger == SceneStateMachine.TransitionTrigger.ON_MARKER && !Objects.equals(marker, tr.marker())) {
                continue;
            }
            if (trigger == SceneStateMachine.TransitionTrigger.ON_WINDOW
                    && (seconds < tr.startSeconds() - 1e-5 || seconds > tr.endSeconds() + 1e-5)) {
                continue;
            }
            if (tr.conditionKey() != null && !tr.conditionKey().isBlank()) {
                Predicate<SceneBranch.Context> pred = conditions == null ? null : conditions.get(tr.conditionKey());
                if (pred == null || !pred.test(context)) continue;
            }
            return executeTransition(tr, null, false);
        }
        return null;
    }

    private StepDecision executeTransition(SceneStateMachine.Transition tr,
                                           SceneStateMachine.QteWindow qte, boolean qteSucceeded) {
        if (tr.popStack()) {
            if (stack.isEmpty()) return StepDecision.FINISH;
            return popToSavedState(tr.crossfadeSeconds(), tr.curve());
        }
        SceneStateMachine.StateNode target = definition.state(tr.targetState());
        if (target == null) return null;
        if (tr.pushStack() && stack.size() < MAX_STACK_DEPTH) {
            stack.push(new StackFrame(current.name(), clipSeconds, loopCount, stateElapsedSeconds));
        }
        enterState(target, 0.0, 0, 0.0);
        return new StepDecision(ActionType.TRANSITION, target, tr.crossfadeSeconds(), tr.curve(),
                0.0, qte, qteSucceeded);
    }

    private StepDecision popToSavedState(double crossfadeSeconds, SceneBlend.Curve curve) {
        StackFrame saved = stack.pop();
        SceneStateMachine.StateNode resumed = definition.state(saved.stateName());
        enterState(resumed, saved.savedSeconds(), saved.savedLoops(), saved.savedElapsed());
        return new StepDecision(ActionType.TRANSITION, resumed, crossfadeSeconds, curve,
                saved.savedSeconds(), null, false);
    }

    private void enterState(SceneStateMachine.StateNode next, double startSec, int startLoops, double startElapsed) {
        this.current = next;
        this.clipSeconds = startSec;
        this.loopCount = startLoops;
        this.stateElapsedSeconds = startElapsed;
        this.qteStates.clear();
    }
}
