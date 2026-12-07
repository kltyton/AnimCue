package com.kltyton.interactiveanimation.scene.composition;

import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneComposition;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Runtime coordinator for {@link SceneComposition} plans (A17).
 *
 * <p>Decoupled from Minecraft's world thread through a {@link Launcher} callback so it works
 * identically on the live server and in pure offline self-tests.</p>
 */
public final class CompositeSceneRuntime implements SceneComposition.Handle {
    @FunctionalInterface
    public interface Launcher {
        SceneHandle launch(SceneSubject subject, SceneId sceneId, Bindings bindings, PlaybackOptions options);
    }

    private final SceneComposition.Plan plan;
    private final SceneSubject defaultSubject;
    private final Bindings defaultBindings;
    private final PlaybackOptions defaultOptions;
    private final Launcher launcher;

    private final boolean[] launched;
    private final SceneHandle[] handles;
    private final boolean[] completed;

    private Status status = Status.RUNNING;
    private double elapsedSeconds;
    private int sequenceIndex;
    private double playbackRate;
    private boolean rateOverridden;

    public CompositeSceneRuntime(SceneComposition.Plan plan,
                                 SceneSubject defaultSubject,
                                 Bindings defaultBindings,
                                 PlaybackOptions defaultOptions,
                                 Launcher launcher) {
        this.plan = Objects.requireNonNull(plan, "plan");
        this.defaultSubject = defaultSubject;
        this.defaultBindings = defaultBindings;
        this.defaultOptions = defaultOptions == null ? PlaybackOptions.DEFAULT : defaultOptions;
        this.playbackRate = this.defaultOptions.advanced().playbackRate();
        this.launcher = Objects.requireNonNull(launcher, "launcher");
        int n = plan.steps().size();
        this.launched = new boolean[n];
        this.handles = new SceneHandle[n];
        this.completed = new boolean[n];
    }

    /** Starts initial step(s) immediately upon creation. */
    public void start() {
        tick(0.0);
    }

    /** Advances the composite graph by {@code deltaSeconds} scaled by {@link #playbackRate()}. */
    public void tick(double deltaSeconds) {
        if (status != Status.RUNNING) return;
        if (Double.isFinite(deltaSeconds) && deltaSeconds > 0.0) {
            elapsedSeconds += deltaSeconds * playbackRate;
        }
        switch (plan.mode()) {
            case SEQUENCE -> tickSequence();
            case PARALLEL -> tickParallel();
            case NESTED -> tickNested();
        }
    }

    private void tickSequence() {
        while (sequenceIndex < plan.steps().size()) {
            if (!launched[sequenceIndex]) {
                SceneComposition.Step step = plan.steps().get(sequenceIndex);
                if (elapsedSeconds < step.delaySeconds()) return;
                if (!launchStep(sequenceIndex)) return;
            }
            SceneHandle h = handles[sequenceIndex];
            SceneHandle.State s = h == null ? SceneHandle.State.CANCELLED : h.state();
            if (s == SceneHandle.State.FINISHED) {
                completed[sequenceIndex] = true;
                sequenceIndex++;
                elapsedSeconds = 0.0; // reset delay timer for next sequential step
                continue;
            }
            if (s == SceneHandle.State.CANCELLED) {
                if (plan.stopAllOnFailure() || plan.steps().get(sequenceIndex).cancelParentOnFailure()) {
                    failAndCancelAll();
                    return;
                }
                completed[sequenceIndex] = true;
                sequenceIndex++;
                elapsedSeconds = 0.0;
                continue;
            }
            return; // current step still running
        }
        status = Status.FINISHED;
    }

    private void tickParallel() {
        int done = 0;
        for (int i = 0; i < plan.steps().size(); i++) {
            SceneComposition.Step step = plan.steps().get(i);
            if (!launched[i]) {
                if (elapsedSeconds >= step.delaySeconds()) {
                    if (!launchStep(i)) return;
                } else {
                    continue;
                }
            }
            SceneHandle h = handles[i];
            SceneHandle.State s = h == null ? SceneHandle.State.CANCELLED : h.state();
            if (s == SceneHandle.State.FINISHED) {
                completed[i] = true;
                done++;
            } else if (s == SceneHandle.State.CANCELLED) {
                if (plan.stopAllOnFailure() || step.cancelParentOnFailure()) {
                    failAndCancelAll();
                    return;
                }
                completed[i] = true;
                done++;
            }
        }
        if (done == plan.steps().size()) {
            status = Status.FINISHED;
        }
    }

    private void tickNested() {
        if (!launched[0]) {
            if (!launchStep(0)) return;
        }
        SceneHandle parent = handles[0];
        SceneHandle.State parentState = parent == null ? SceneHandle.State.CANCELLED : parent.state();
        if (parentState == SceneHandle.State.CANCELLED) {
            failAndCancelAll();
            return;
        }
        // Launch scheduled child steps while parent is active.
        for (int i = 1; i < plan.steps().size(); i++) {
            SceneComposition.Step child = plan.steps().get(i);
            if (!launched[i] && elapsedSeconds >= child.delaySeconds()) {
                if (!launchStep(i)) return;
            }
            if (launched[i] && !completed[i]) {
                SceneHandle ch = handles[i];
                SceneHandle.State cs = ch == null ? SceneHandle.State.CANCELLED : ch.state();
                if (cs == SceneHandle.State.FINISHED) {
                    completed[i] = true;
                } else if (cs == SceneHandle.State.CANCELLED) {
                    completed[i] = true;
                    if (child.cancelParentOnFailure()) {
                        failAndCancelAll();
                        return;
                    }
                }
            }
        }
        if (parentState == SceneHandle.State.FINISHED) {
            completed[0] = true;
            // Gracefully cancel any remaining child overlays when parent ends.
            for (int i = 1; i < handles.length; i++) {
                if (handles[i] != null && handles[i].state() != SceneHandle.State.FINISHED
                        && handles[i].state() != SceneHandle.State.CANCELLED) {
                    handles[i].cancel();
                }
                completed[i] = true;
            }
            status = Status.FINISHED;
        }
    }

    private boolean launchStep(int index) {
        SceneComposition.Step step = plan.steps().get(index);
        launched[index] = true;
        SceneSubject subject = step.subjectOverride() != null ? step.subjectOverride() : defaultSubject;
        Bindings bindings = step.bindingsOverride() != null ? step.bindingsOverride() : defaultBindings;
        PlaybackOptions baseOpts = step.optionsOverride() != null ? step.optionsOverride() : defaultOptions;
        PlaybackOptions opts = baseOpts.layer(step.layer());
        if (rateOverridden && step.optionsOverride() == null) {
            opts = opts.playbackRate(playbackRate);
        }
        try {
            SceneHandle handle = launcher.launch(subject, step.sceneId(), bindings, opts);
            handles[index] = handle;
            if (handle == null) {
                if (plan.stopAllOnFailure() || step.cancelParentOnFailure()) {
                    failAndCancelAll();
                    return false;
                }
                completed[index] = true;
            }
            return true;
        } catch (RuntimeException error) {
            if (plan.stopAllOnFailure() || step.cancelParentOnFailure()) {
                failAndCancelAll();
                return false;
            }
            completed[index] = true;
            return true;
        }
    }

    private void failAndCancelAll() {
        cancelHandles();
        status = Status.FAILED;
    }

    private void cancelHandles() {
        for (SceneHandle h : handles) {
            if (h != null && h.state() != SceneHandle.State.FINISHED && h.state() != SceneHandle.State.CANCELLED) {
                try {
                    h.cancel();
                } catch (RuntimeException ignored) {}
            }
        }
    }

    public boolean isClosed() {
        return status != Status.RUNNING;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public List<SceneHandle> activeHandles() {
        List<SceneHandle> out = new ArrayList<>();
        for (SceneHandle h : handles) {
            if (h != null && h.state() != SceneHandle.State.FINISHED && h.state() != SceneHandle.State.CANCELLED) {
                out.add(h);
            }
        }
        return List.copyOf(out);
    }

    @Override
    public int completedStepCount() {
        int count = 0;
        for (boolean c : completed) if (c) count++;
        return count;
    }

    @Override
    public int totalStepCount() {
        return plan.steps().size();
    }

    @Override
    public void cancel() {
        if (status != Status.RUNNING) return;
        cancelHandles();
        status = Status.CANCELLED;
    }

    @Override
    public void setPlaybackRate(double rate) {
        if (status != Status.RUNNING) {
            throw new IllegalStateException("The composite scene has ended");
        }
        this.playbackRate = TickRateClock.validateTimeScale(rate);
        this.rateOverridden = true;
        for (SceneHandle h : handles) {
            if (h != null && h.state() != SceneHandle.State.FINISHED && h.state() != SceneHandle.State.CANCELLED) {
                try {
                    h.setPlaybackRate(this.playbackRate);
                } catch (UnsupportedOperationException | IllegalStateException ignored) {
                    // Tolerate custom or already-closed handles.
                }
            }
        }
    }

    @Override
    public double playbackRate() {
        return playbackRate;
    }
}
