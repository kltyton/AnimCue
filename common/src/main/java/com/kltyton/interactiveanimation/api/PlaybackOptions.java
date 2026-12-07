package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import com.kltyton.interactiveanimation.scene.playback.SpatialPlacementSolver;
import com.kltyton.interactiveanimation.scene.terrain.WorldMotionCorrector;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public record PlaybackOptions(boolean snapWithoutTransition, boolean checkApproachPath, double alignmentTolerance,
                              boolean lockDrivenMovement, boolean pauseSubjectAi, boolean lockAttack,
                              boolean lockInteraction, CameraMode camera, Entity carrier,
                              Consumer<AlignmentResult> alignment, Consumer<Marker> marker,
                              Consumer<SoundKeyframe> sound, Consumer<ParticleKeyframe> particle,
                              Advanced advanced) {
    public static final PlaybackOptions DEFAULT = new PlaybackOptions(true, false, 0.0625,
            true, false, false, false, CameraMode.AUTO, null, ignored -> {}, ignored -> {}, null, null,
            Advanced.DEFAULT);

    public PlaybackOptions(boolean snapWithoutTransition, boolean checkApproachPath, double alignmentTolerance,
                           boolean lockDrivenMovement, boolean pauseSubjectAi, boolean lockAttack,
                           boolean lockInteraction, CameraMode camera, Entity carrier,
                           Consumer<AlignmentResult> alignment, Consumer<Marker> marker) {
        this(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement, pauseSubjectAi,
                lockAttack, lockInteraction, camera, carrier, alignment, marker, null, null, Advanced.DEFAULT);
    }

    public PlaybackOptions(boolean snapWithoutTransition, boolean checkApproachPath, double alignmentTolerance,
                           boolean lockDrivenMovement, boolean pauseSubjectAi, boolean lockAttack,
                           boolean lockInteraction, CameraMode camera, Entity carrier,
                           Consumer<AlignmentResult> alignment, Consumer<Marker> marker,
                           Consumer<SoundKeyframe> sound, Consumer<ParticleKeyframe> particle) {
        this(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement, pauseSubjectAi,
                lockAttack, lockInteraction, camera, carrier, alignment, marker, sound, particle, Advanced.DEFAULT);
    }

    public PlaybackOptions {
        if (!Double.isFinite(alignmentTolerance) || alignmentTolerance < 0) {
            throw new IllegalArgumentException("Invalid alignment tolerance");
        }
        Objects.requireNonNull(camera, "camera");
        Objects.requireNonNull(alignment, "alignment");
        Objects.requireNonNull(marker, "marker");
        advanced = advanced == null ? Advanced.DEFAULT : advanced;
    }

    public PlaybackOptions alignment(boolean snap, boolean checkPath, double tolerance, Consumer<AlignmentResult> handler) {
        return new PlaybackOptions(snap, checkPath, tolerance, lockDrivenMovement, pauseSubjectAi, lockAttack,
                lockInteraction, camera, carrier, handler, marker, sound, particle, advanced);
    }

    public PlaybackOptions controls(boolean lockDriven, boolean subjectAi, boolean attack, boolean interaction) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDriven, subjectAi,
                attack, interaction, camera, carrier, alignment, marker, sound, particle, advanced);
    }

    public PlaybackOptions camera(CameraMode mode) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, mode, carrier, alignment, marker, sound, particle, advanced);
    }

    public PlaybackOptions carrier(Entity carrier) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, camera, carrier, alignment, marker, sound, particle, advanced);
    }

    public PlaybackOptions markers(Consumer<Marker> handler) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, camera, carrier, alignment, handler, sound, particle, advanced);
    }

    public PlaybackOptions sounds(Consumer<SoundKeyframe> handler) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, camera, carrier, alignment, marker,
                Objects.requireNonNull(handler, "handler"), particle, advanced);
    }

    public PlaybackOptions particles(Consumer<ParticleKeyframe> handler) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, camera, carrier, alignment, marker, sound,
                Objects.requireNonNull(handler, "handler"), advanced);
    }

    public PlaybackOptions recovery(SceneRecovery.Policy policy) {
        return withAdvanced(advanced.withRecovery(policy, advanced.recoveryHandler()));
    }

    public PlaybackOptions recovery(SceneRecovery.Policy policy, Consumer<SceneRecovery.Event> handler) {
        return withAdvanced(advanced.withRecovery(policy, handler));
    }

    public PlaybackOptions blend(SceneBlend.Config blendConfig) {
        return withAdvanced(advanced.withBlend(blendConfig));
    }

    public PlaybackOptions anchor(String anchorId, TargetAnchor.Provider provider) {
        return withAdvanced(advanced.withAnchorProvider(anchorId, provider));
    }

    public PlaybackOptions warp(String role, MotionWarp.Window window) {
        return withAdvanced(advanced.withWarpWindow(role, window));
    }

    public PlaybackOptions warpTarget(String anchorId, MotionWarp.Target target) {
        Objects.requireNonNull(target, "target");
        return anchor(anchorId, ctx -> new TargetAnchor.Transform(
                target.position(),
                new org.joml.Quaternionf().rotationY((float) Math.toRadians(-target.yaw())),
                target.yaw(),
                new Vec3(-Math.sin(Math.toRadians(target.yaw())), 0.0, Math.cos(Math.toRadians(target.yaw()))),
                new TargetAnchor.TargetMetrics(target.clearanceRadius() * 2.0, 1.8, 1.62, 1.0, 0.08),
                TargetAnchor.ResolutionTier.EXPLICIT));
    }

    public PlaybackOptions ik(String role, IkConstraint.Spec constraint) {
        return withAdvanced(advanced.withIkConstraint(role, constraint));
    }

    public PlaybackOptions branchCondition(String conditionKey, Predicate<SceneBranch.Context> predicate) {
        return withAdvanced(advanced.withBranchCondition(conditionKey, predicate));
    }

    public PlaybackOptions onBranch(Consumer<SceneBranch.Event> handler) {
        return withAdvanced(advanced.withBranchHandler(handler));
    }

    public PlaybackOptions branchSubject(SceneBranch.SubjectSwitcher switcher) {
        return withAdvanced(advanced.withBranchSubjectSwitcher(switcher));
    }

    public PlaybackOptions latencyCompensation(double scale) {
        return withAdvanced(advanced.withLatencyCompensationScale(scale));
    }

    public PlaybackOptions priority(ScenePriority.Config priorityConfig) {
        return withAdvanced(advanced.withPriority(priorityConfig));
    }

    public PlaybackOptions smartRelocate(SpatialPlacementSolver.Options relocateOptions) {
        return withAdvanced(advanced.withSmartRelocate(relocateOptions));
    }

    public PlaybackOptions prediction(UUID predictionId) {
        return withAdvanced(advanced.withPredictionId(predictionId));
    }

    public PlaybackOptions stateMachine(SceneStateMachine.Definition machine) {
        return withAdvanced(advanced.withStateMachine(machine));
    }

    public PlaybackOptions onQte(Consumer<SceneStateMachine.QteEvent> handler) {
        return withAdvanced(advanced.withQteHandler(handler));
    }

    public PlaybackOptions groundSnap(boolean enabled) {
        return withAdvanced(advanced.withGroundSnap(enabled));
    }

    /** Configures bone-mask ownership and multi-scene layering mode (A15/A16). */
    public PlaybackOptions layer(SceneLayer.Config layerConfig) {
        return withAdvanced(advanced.withLayer(layerConfig));
    }

    /** Configures VoxelShape, ceiling, fluid, cliff, and bystander motion correction (A10/A11/A14). */
    public PlaybackOptions worldMotion(WorldMotionCorrector.Policy motionPolicy) {
        return withAdvanced(advanced.withWorldMotion(motionPolicy));
    }

    /** Configures TickRate / freeze / low-TPS playback clock mode (A05). */
    public PlaybackOptions clockMode(TickRateClock.Mode mode) {
        return withAdvanced(advanced.withClockMode(mode));
    }

    /** Configures dynamic mid-scene path/environment replanning (A12). */
    public PlaybackOptions planner(ScenePlanner.Plan plan) {
        return withAdvanced(advanced.withPlanner(plan));
    }

    /**
     * Configures the initial per-scene local playback rate multiplier ({@code 1.0} = normal, {@code 0.0} = paused/hitstop).
     * Mutable at runtime via {@link SceneHandle#setPlaybackRate(double)} and preserved across {@code branchTo}.
     */
    public PlaybackOptions playbackRate(double rate) {
        return withAdvanced(advanced.withPlaybackRate(rate));
    }

    /**
     * Configures a dynamic per-tick local time-scale provider evaluated against the running {@link SceneHandle}.
     * Composes multiplicatively with {@link #playbackRate(double)} and the host world clock, and is preserved
     * across {@link SceneHandle#branchTo(SceneId, SceneBranch.Transition)}.
     *
     * <p>Use {@link com.kltyton.interactiveanimation.api.compat.TimeScaleRegistry#forRole(String)} or
     * {@link com.kltyton.interactiveanimation.api.compat.TimeScaleRegistry#forAllParticipants()} to follow
     * cross-mod entity time dilation without hard coupling.</p>
     */
    public PlaybackOptions timeScale(ToDoubleFunction<SceneHandle> provider) {
        return withAdvanced(advanced.withTimeScaleProvider(provider));
    }

    private PlaybackOptions withAdvanced(Advanced next) {
        return new PlaybackOptions(snapWithoutTransition, checkApproachPath, alignmentTolerance, lockDrivenMovement,
                pauseSubjectAi, lockAttack, lockInteraction, camera, carrier, alignment, marker, sound, particle, next);
    }

    public enum CameraMode { AUTO, VANILLA, FOLLOW, LOCKED }

    public record Marker(SceneHandle playback, String instruction, double seconds) {}

    public record SoundKeyframe(SceneHandle playback, String role, String effect, String locator,
                                double seconds, Vec3 position) {}

    public record ParticleKeyframe(SceneHandle playback, String role, String effect, String locator,
                                   String script, double seconds, Vec3 position) {}

    public record Advanced(SceneRecovery.Policy recoveryPolicy,
                           Consumer<SceneRecovery.Event> recoveryHandler,
                           SceneBlend.Config blendOverride,
                           Map<String, TargetAnchor.Provider> anchorProviders,
                           Map<String, List<MotionWarp.Window>> roleWarpWindows,
                           Map<String, List<IkConstraint.Spec>> roleIkConstraints,
                           Map<String, Predicate<SceneBranch.Context>> branchConditions,
                           Consumer<SceneBranch.Event> branchHandler,
                           SceneBranch.SubjectSwitcher branchSubjectSwitcher,
                           double latencyCompensationScale,
                           ScenePriority.Config priority,
                           SpatialPlacementSolver.Options smartRelocate,
                           UUID predictionId,
                           SceneStateMachine.Definition stateMachineOverride,
                           Consumer<SceneStateMachine.QteEvent> qteHandler,
                           boolean groundSnap,
                           SceneLayer.Config layer,
                           WorldMotionCorrector.Policy worldMotion,
                           TickRateClock.Mode clockMode,
                           ScenePlanner.Plan planner,
                           double playbackRate,
                           ToDoubleFunction<SceneHandle> timeScaleProvider) {
        public static final Advanced DEFAULT = new Advanced(
                SceneRecovery.Policy.DEFAULT,
                ignored -> {},
                null,
                Map.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                ignored -> {},
                null,
                1.0,
                ScenePriority.Config.DEFAULT,
                SpatialPlacementSolver.Options.DISABLED,
                null,
                null,
                ignored -> {},
                false,
                SceneLayer.Config.BASE,
                WorldMotionCorrector.Policy.DISABLED,
                TickRateClock.Mode.TICK_RATE_AWARE,
                ScenePlanner.Plan.DISABLED,
                1.0,
                null);

        /** Backward-compatible 0.4.1 constructor. */
        public Advanced(SceneRecovery.Policy recoveryPolicy,
                        Consumer<SceneRecovery.Event> recoveryHandler,
                        SceneBlend.Config blendOverride,
                        Map<String, TargetAnchor.Provider> anchorProviders,
                        Map<String, List<MotionWarp.Window>> roleWarpWindows,
                        Map<String, List<IkConstraint.Spec>> roleIkConstraints,
                        Map<String, Predicate<SceneBranch.Context>> branchConditions,
                        Consumer<SceneBranch.Event> branchHandler,
                        SceneBranch.SubjectSwitcher branchSubjectSwitcher,
                        double latencyCompensationScale,
                        ScenePriority.Config priority,
                        SpatialPlacementSolver.Options smartRelocate,
                        UUID predictionId,
                        SceneStateMachine.Definition stateMachineOverride,
                        Consumer<SceneStateMachine.QteEvent> qteHandler,
                        boolean groundSnap,
                        SceneLayer.Config layer,
                        WorldMotionCorrector.Policy worldMotion,
                        TickRateClock.Mode clockMode,
                        ScenePlanner.Plan planner) {
            this(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, 1.0, null);
        }

        /** Backward-compatible 0.3.x / 0.4.0 constructor. */
        public Advanced(SceneRecovery.Policy recoveryPolicy,
                        Consumer<SceneRecovery.Event> recoveryHandler,
                        SceneBlend.Config blendOverride,
                        Map<String, TargetAnchor.Provider> anchorProviders,
                        Map<String, List<MotionWarp.Window>> roleWarpWindows,
                        Map<String, List<IkConstraint.Spec>> roleIkConstraints,
                        Map<String, Predicate<SceneBranch.Context>> branchConditions,
                        Consumer<SceneBranch.Event> branchHandler,
                        SceneBranch.SubjectSwitcher branchSubjectSwitcher,
                        double latencyCompensationScale,
                        ScenePriority.Config priority,
                        SpatialPlacementSolver.Options smartRelocate,
                        UUID predictionId,
                        SceneStateMachine.Definition stateMachineOverride,
                        Consumer<SceneStateMachine.QteEvent> qteHandler,
                        boolean groundSnap) {
            this(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    SceneLayer.Config.BASE, WorldMotionCorrector.Policy.DISABLED,
                    TickRateClock.Mode.TICK_RATE_AWARE, ScenePlanner.Plan.DISABLED);
        }

        /** Backward-compatible 0.2.0 constructor. */
        public Advanced(SceneRecovery.Policy recoveryPolicy,
                        Consumer<SceneRecovery.Event> recoveryHandler,
                        SceneBlend.Config blendOverride,
                        Map<String, TargetAnchor.Provider> anchorProviders,
                        Map<String, List<MotionWarp.Window>> roleWarpWindows,
                        Map<String, List<IkConstraint.Spec>> roleIkConstraints,
                        Map<String, Predicate<SceneBranch.Context>> branchConditions,
                        Consumer<SceneBranch.Event> branchHandler,
                        SceneBranch.SubjectSwitcher branchSubjectSwitcher,
                        double latencyCompensationScale) {
            this(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    ScenePriority.Config.DEFAULT, SpatialPlacementSolver.Options.DISABLED, null, null, ignored -> {}, false);
        }

        public Advanced {
            recoveryPolicy = recoveryPolicy == null ? SceneRecovery.Policy.DEFAULT : recoveryPolicy;
            recoveryHandler = recoveryHandler == null ? ignored -> {} : recoveryHandler;
            anchorProviders = Map.copyOf(anchorProviders == null ? Map.of() : anchorProviders);
            roleWarpWindows = copyListMap(roleWarpWindows);
            roleIkConstraints = copyListMap(roleIkConstraints);
            branchConditions = Map.copyOf(branchConditions == null ? Map.of() : branchConditions);
            branchHandler = branchHandler == null ? ignored -> {} : branchHandler;
            if (!Double.isFinite(latencyCompensationScale) || latencyCompensationScale < 0.0 || latencyCompensationScale > 1.5) {
                throw new IllegalArgumentException("latencyCompensationScale must be within [0.0, 1.5]");
            }
            priority = priority == null ? ScenePriority.Config.DEFAULT : priority;
            smartRelocate = smartRelocate == null ? SpatialPlacementSolver.Options.DISABLED : smartRelocate;
            qteHandler = qteHandler == null ? ignored -> {} : qteHandler;
            layer = layer == null ? SceneLayer.Config.BASE : layer;
            worldMotion = worldMotion == null ? WorldMotionCorrector.Policy.DISABLED : worldMotion;
            clockMode = clockMode == null ? TickRateClock.Mode.TICK_RATE_AWARE : clockMode;
            planner = planner == null ? ScenePlanner.Plan.DISABLED : planner;
            playbackRate = TickRateClock.validateTimeScale(playbackRate);
        }

        private static <T> Map<String, List<T>> copyListMap(Map<String, List<T>> input) {
            if (input == null || input.isEmpty()) return Map.of();
            var copy = new LinkedHashMap<String, List<T>>();
            input.forEach((k, v) -> copy.put(k, List.copyOf(v)));
            return Collections.unmodifiableMap(copy);
        }

        public Advanced withRecovery(SceneRecovery.Policy policy, Consumer<SceneRecovery.Event> handler) {
            return new Advanced(policy, handler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withBlend(SceneBlend.Config blend) {
            return new Advanced(recoveryPolicy, recoveryHandler, blend, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withAnchorProvider(String id, TargetAnchor.Provider provider) {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("anchorId must not be blank");
            var next = new LinkedHashMap<>(anchorProviders);
            next.put(id, Objects.requireNonNull(provider, "provider"));
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, next, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withWarpWindow(String role, MotionWarp.Window window) {
            if (role == null || role.isBlank()) throw new IllegalArgumentException("role must not be blank");
            var next = new LinkedHashMap<String, List<MotionWarp.Window>>();
            roleWarpWindows.forEach((k, v) -> next.put(k, new ArrayList<>(v)));
            next.computeIfAbsent(role, ignored -> new ArrayList<>()).add(Objects.requireNonNull(window, "window"));
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, next, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withIkConstraint(String role, IkConstraint.Spec constraint) {
            if (role == null || role.isBlank()) throw new IllegalArgumentException("role must not be blank");
            var next = new LinkedHashMap<String, List<IkConstraint.Spec>>();
            roleIkConstraints.forEach((k, v) -> next.put(k, new ArrayList<>(v)));
            next.computeIfAbsent(role, ignored -> new ArrayList<>()).add(Objects.requireNonNull(constraint, "constraint"));
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, next,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withBranchCondition(String key, Predicate<SceneBranch.Context> predicate) {
            if (key == null || key.isBlank()) throw new IllegalArgumentException("conditionKey must not be blank");
            var next = new LinkedHashMap<>(branchConditions);
            next.put(key, Objects.requireNonNull(predicate, "predicate"));
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    next, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withBranchHandler(Consumer<SceneBranch.Event> handler) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, handler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withBranchSubjectSwitcher(SceneBranch.SubjectSwitcher switcher) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, switcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withLatencyCompensationScale(double scale) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, scale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withPriority(ScenePriority.Config nextPriority) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    nextPriority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withSmartRelocate(SpatialPlacementSolver.Options relocate) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, relocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withPredictionId(UUID nextPredictionId) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, nextPredictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withStateMachine(SceneStateMachine.Definition machine) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, machine, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withQteHandler(Consumer<SceneStateMachine.QteEvent> handler) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, handler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withGroundSnap(boolean enabled) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, enabled,
                    layer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withLayer(SceneLayer.Config nextLayer) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    nextLayer, worldMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withWorldMotion(WorldMotionCorrector.Policy nextMotion) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, nextMotion, clockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withClockMode(TickRateClock.Mode nextClockMode) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, nextClockMode, planner, playbackRate, timeScaleProvider);
        }

        public Advanced withPlanner(ScenePlanner.Plan nextPlanner) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, nextPlanner, playbackRate, timeScaleProvider);
        }

        public Advanced withPlaybackRate(double nextRate) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, nextRate, timeScaleProvider);
        }

        public Advanced withTimeScaleProvider(ToDoubleFunction<SceneHandle> nextProvider) {
            return new Advanced(recoveryPolicy, recoveryHandler, blendOverride, anchorProviders, roleWarpWindows, roleIkConstraints,
                    branchConditions, branchHandler, branchSubjectSwitcher, latencyCompensationScale,
                    priority, smartRelocate, predictionId, stateMachineOverride, qteHandler, groundSnap,
                    layer, worldMotion, clockMode, planner, playbackRate, nextProvider);
        }
    }
}
