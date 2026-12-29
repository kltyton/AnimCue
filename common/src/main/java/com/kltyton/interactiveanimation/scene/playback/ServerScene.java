package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.AlignmentResult;
import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneDiagnostics;
import com.kltyton.interactiveanimation.api.SceneEvents;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneLayer;
import com.kltyton.interactiveanimation.api.ScenePlanner;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.SceneTransaction;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.scene.anchor.SemanticAnchorResolver;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.asset.SceneReloadMigrator;
import com.kltyton.interactiveanimation.scene.branch.BranchEvaluator;
import com.kltyton.interactiveanimation.scene.compat.PlayerPositionSync;
import com.kltyton.interactiveanimation.scene.compat.TickRateCompat;
import com.kltyton.interactiveanimation.scene.entity.DisplayEntityDriver;
import com.kltyton.interactiveanimation.scene.event.AuthoritativeEventLedger;
import com.kltyton.interactiveanimation.scene.frame.MovingFrameTracker;
import com.kltyton.interactiveanimation.scene.fsm.SceneStateMachineRuntime;
import com.kltyton.interactiveanimation.scene.layer.BoneOwnershipArbiter;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import com.kltyton.interactiveanimation.scene.network.DeltaFrameCodec;
import com.kltyton.interactiveanimation.scene.network.NetworkLatencyTracker;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import com.kltyton.interactiveanimation.scene.network.ServerPoseHistory;
import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import com.kltyton.interactiveanimation.scene.planning.DynamicPathReplanner;
import com.kltyton.interactiveanimation.scene.planning.SceneReplanner;
import com.kltyton.interactiveanimation.scene.prop.ScenePropManager;
import com.kltyton.interactiveanimation.scene.recovery.SafePositionResolver;
import com.kltyton.interactiveanimation.scene.recovery.SceneRecoveryGuard;
import com.kltyton.interactiveanimation.scene.terrain.WorldMotionCorrector;
import com.kltyton.interactiveanimation.scene.warp.MotionWarpSolver;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

final class ServerScene implements SceneHandle {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final UUID id = UUID.randomUUID();
    private final ServerLevel level;
    private final SceneSubject subject;
    private final PlaybackOptions options;
    private final SceneTransport transport;
    private final Bindings initialBindings;
    private final Map<String, Object> bindings = new LinkedHashMap<>();
    private final Map<String, Role> roles = new LinkedHashMap<>();
    private final Map<String, AlignmentResult> alignment = new LinkedHashMap<>();
    private final Set<Entity> entities = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<ServerPlayer> viewers = new HashSet<>();
    private final List<AnimationControls.Lease> subjectLeases = new ArrayList<>();
    private final Set<String> alignmentNotified = new HashSet<>();
    private final Map<String, TargetAnchor.Provider> dynamicAnchors = new HashMap<>();
    private final NetworkLatencyTracker latencyTracker = new NetworkLatencyTracker();
    private final ScenePropManager propManager = new ScenePropManager();
    private final MolangVariableStore molangVars = new MolangVariableStore();
    private final List<Runnable> combatRestores = new ArrayList<>();

    // 0.4.1 P0/P1 subsystems (A02, A03, A04, A05, A12, A13)
    private final AuthoritativeEventLedger eventLedger = new AuthoritativeEventLedger(id);
    private final DeltaFrameCodec deltaCodec = new DeltaFrameCodec();
    private final ServerPoseHistory poseHistory = new ServerPoseHistory();
    private final TickRateClock clock;
    private final MovingFrameTracker movingFrameTracker = new MovingFrameTracker();
    private final SceneReplanner replanner;

    private SceneStateMachineRuntime stateMachineRuntime;
    private SceneSubject.Frame relocatedOriginFrame;
    private WorldFrameRegistry.ReferenceFrame activeWorldFrame;

    private SceneDefinition definition;
    private ScenePacket.Start startPacket;
    private ScenePacket.Frame lastBroadcastFrame;
    private long startTick;
    private double transitionElapsedTicks;
    private double startOffsetSeconds;
    private double localPlaybackRate;
    private ToDoubleFunction<SceneHandle> timeScaleProvider;
    private boolean resetFramePending = true;
    private State state = State.APPROACHING;
    private double seconds;
    private int marker;
    private int sequence;
    private int branchDepth;
    private final SceneEffectDispatcher effects = new SceneEffectDispatcher();
    private boolean primaryStarted;
    private Runnable activePrimaryStop;
    private boolean finalFrame;
    private boolean forceNextBroadcast;
    private ScenePacket.Branch pendingBranch;

    ServerScene(ServerLevel level, SceneSubject subject, SceneDefinition definition, Bindings bindings,
                PlaybackOptions options, SceneTransport transport) {
        this.level = level;
        this.subject = subject;
        this.definition = definition;
        this.initialBindings = bindings;
        this.options = options;
        this.transport = transport;
        this.startTick = level.getGameTime();
        this.activePrimaryStop = subject.stop();
        this.clock = new TickRateClock(options.advanced().clockMode(), 0.0);
        this.localPlaybackRate = options.advanced().playbackRate();
        this.timeScaleProvider = options.advanced().timeScaleProvider();
        this.clock.setLocalTimeScale(this.localPlaybackRate);
        this.replanner = options.advanced().planner().enabled()
                ? new SceneReplanner(options.advanced().planner()) : null;
        this.dynamicAnchors.putAll(options.advanced().anchorProviders());
        this.bindings.putAll(bindings.resolve(definition));
        if (subject.entity() != null) {
            entities.add(subject.entity());
            this.activeWorldFrame = WorldFrameRegistry.resolve(level, subject.entity(), subject.entity().position());
            this.movingFrameTracker.update(this.activeWorldFrame, 0.0);
        }
        SceneStateMachine.Definition smDef = options.advanced().stateMachineOverride() != null
                ? options.advanced().stateMachineOverride() : definition.stateMachine();
        if (smDef != null) {
            this.stateMachineRuntime = new SceneStateMachineRuntime(smDef);
        }
        List<ScenePacket.Role> wire = buildRoles(definition, this.bindings, bindings.boneMappings(), true);
        this.startPacket = createStartPacket(definition, wire);
    }

    private List<ScenePacket.Role> buildRoles(SceneDefinition def, Map<String, Object> resolvedBindings,
                                              Map<String, Map<String, String>> boneMappings, boolean initial) {
        var wire = new ArrayList<ScenePacket.Role>(def.participants().size());
        int index = 0;
        for (var participant : def.participants()) {
            Object instance = resolvedBindings.get(participant.role());
            Entity entity = instance instanceof Entity value ? value : null;
            if (initial) {
                if (entity != null && (!valid(entity) || !entities.add(entity))) {
                    throw new IllegalArgumentException("Unavailable or duplicate entity for " + participant.role());
                }
                if (entity instanceof ServerPlayer player && !transport.available(player)) {
                    throw new IllegalArgumentException("Player for " + participant.role() + " lacks scene networking");
                }
            }
            Role previous = roles.get(participant.role());
            var role = new Role(index++, participant, entity, previous);
            roles.put(participant.role(), role);
            wire.add(new ScenePacket.Role(entity == null ? -1 : entity.getId(),
                    instance instanceof ItemStack item ? item.copy() : null,
                    instance instanceof BlockState block ? block : null,
                    role.driven(), boneMappings.getOrDefault(participant.role(), Map.of())));
        }
        return wire;
    }

    private ScenePacket.Start createStartPacket(SceneDefinition def, List<ScenePacket.Role> wire) {
        int primary = subject.entity() == null ? -1 : subject.entity().getId();
        return new ScenePacket.Start(def.id(), primary, subject.nativePlayback(), options.camera(),
                options.lockDrivenMovement(), options.lockAttack(), options.lockInteraction(), wire,
                effectiveBlend(def), options.advanced().latencyCompensationScale(),
                options.advanced().recoveryPolicy().clientStaleTimeoutTicks(),
                options.advanced().predictionId(), options.advanced().layer());
    }

    private SceneBlend.Config effectiveBlend(SceneDefinition def) {
        SceneBlend.Config override = options.advanced().blendOverride();
        return override != null ? override : def.blend();
    }

    /** Side-effect-free preflight check used by transactional launch (A01) before preemption/lease acquisition. */
    SceneTransaction.AbortReason preflightAlignment() {
        for (Role role : roles.values()) {
            if (!role.driven()) continue;
            BoneTrack.Pose target = role.sample(0);
            boolean warpedStart = role.hasStartWarp();
            if (!warpedStart && subject.transitionTicks() == 0 && !options.snapWithoutTransition()
                    && role.initial.position().distanceTo(target.position()) > options.alignmentTolerance()) {
                return SceneTransaction.AbortReason.ALIGNMENT_FAILED;
            }
            if (!warpedStart && options.checkApproachPath() && subject.transitionTicks() == 0
                    && !SceneCollision.canApproach(role.entity, role.entity.position(), target.position())) {
                return SceneTransaction.AbortReason.PATH_BLOCKED;
            }
        }
        return SceneTransaction.AbortReason.NONE;
    }

    void start() {
        try {
            if (options.carrier() != null && !valid(options.carrier())) {
                throw new IllegalArgumentException("Unavailable scene carrier");
            }
            // Optional intelligent spatial relocation (auto-rotates/shifts scene away from walls before checking paths).
            if (options.advanced().smartRelocate().enabled()) {
                var footprints = new ArrayList<SpatialPlacementSolver.ParticipantFootprint>();
                for (Role role : roles.values()) {
                    if (role.driven() && role.participant.root() != null) {
                        Vec3 local0 = role.participant.root().sample(0.0).position().scale(1.0 / 16.0);
                        footprints.add(new SpatialPlacementSolver.ParticipantFootprint(role.entity, local0));
                    }
                }
                if (!footprints.isEmpty()) {
                    SceneSubject.Frame baseFrame = subject.frame().get();
                    SpatialPlacementSolver.Result relocated = SpatialPlacementSolver.solve(
                            level, baseFrame.position(), baseFrame.yaw(), footprints, options.advanced().smartRelocate());
                    if (relocated.relocated() && relocated.clear()) {
                        relocatedOriginFrame = new SceneSubject.Frame(relocated.origin(), relocated.yaw());
                        for (Role role : roles.values()) {
                            role.motion.switchReference(() -> relocatedOriginFrame, role.participant.root(), 0.0);
                        }
                        SceneEvents.emit(SceneEvents.Type.RELOCATED, this, level.getGameTime(), 0.0,
                                relocated.origin().toString());
                    }
                }
            }
            for (Role role : roles.values()) {
                if (!role.driven()) continue;
                BoneTrack.Pose target = role.sample(0);
                boolean warpedStart = role.hasStartWarp();
                if (!warpedStart && subject.transitionTicks() == 0 && !options.snapWithoutTransition()
                        && role.initial.position().distanceTo(target.position()) > options.alignmentTolerance()) {
                    finishAlignment(role, AlignmentResult.Status.MISALIGNED, target.position());
                    finish(State.CANCELLED, false);
                    return;
                }
                if (!warpedStart && options.checkApproachPath() && subject.transitionTicks() == 0
                        && !SceneCollision.canApproach(role.entity, role.entity.position(), target.position())) {
                    finishAlignment(role, AlignmentResult.Status.BLOCKED, target.position());
                    finish(State.CANCELLED, false);
                    return;
                }
            }

            if (subject.entity() != null) {
                combatRestores.add(CombatBridgeRegistry.suspendAll(subject.entity()));
            }
            if (subject.entity() instanceof Mob && options.pauseSubjectAi()) {
                subjectLeases.add(AnimationControls.acquire(subject.entity(), new AnimationControls.Options(true, false, false, false)));
            }
            for (Role role : roles.values()) {
                role.acquireControls();
                if (role.entity != null) {
                    combatRestores.add(CombatBridgeRegistry.suspendAll(role.entity));
                }
            }
            primaryStarted = true;
            subject.play().run();
            SceneEvents.emit(SceneEvents.Type.STARTED, this, level.getGameTime(), 0.0, definition.id().toString());
            tick();
        } catch (RuntimeException error) {
            finish(State.CANCELLED, false);
            throw error;
        }
    }

    void tick() {
        if (closed()) return;
        if (finalFrame) {
            if (stateMachineRuntime != null) {
                var ctx = new SceneBranch.Context(this, definition.id(), seconds, null, sceneMolangContext());
                var decision = stateMachineRuntime.onClipEnd(seconds, ctx, options.advanced().branchConditions());
                if (applyStateMachineDecision(decision)) return;
            }
            if (tryEndBranch()) return;
            finish(State.FINISHED, true);
            return;
        }

        try {
            if (!checkHealthAndRecover()) return;
            tickScene();
        } catch (RuntimeException error) {
            finish(State.CANCELLED, false);
            LOGGER.error("Interactive animation {} failed", definition.id(), error);
        }
    }

    private boolean checkHealthAndRecover() {
        SceneRecovery.Policy policy = options.advanced().recoveryPolicy();
        if (!subject.valid().getAsBoolean()) {
            triggerRecovery(SceneRecovery.Reason.SUBJECT_INVALID, null, subject.entity(), true);
            return false;
        }
        if (subject.entity() != null) {
            SceneRecovery.Reason subjReason = SceneRecoveryGuard.classifyEntity(
                    subject.entity(), level, null, 0.0);
            if (subjReason != null) {
                triggerRecovery(subjReason, null, subject.entity(), true);
                return false;
            }
        }
        for (Role role : roles.values()) {
            if (role.detached || role.visualOnly) continue;
            if (role.carrier != null) {
                SceneRecovery.Reason carrierReason = SceneRecoveryGuard.classifyEntity(role.carrier, level, null, 0.0);
                if (carrierReason != null) {
                    if (!handleRoleAnomaly(role, SceneRecovery.Reason.CARRIER_LOST, policy)) return false;
                    continue;
                }
            }
            if (role.entity == null) continue;
            double tpThreshold = role.driven() ? policy.teleportThreshold() : 0.0;
            SceneRecovery.Reason reason = SceneRecoveryGuard.classifyEntity(
                    role.entity, level, role.lastExpectedPos, tpThreshold);
            if (reason != null) {
                if (!handleRoleAnomaly(role, reason, policy)) return false;
            }
        }
        return !closed();
    }

    private boolean handleRoleAnomaly(Role role, SceneRecovery.Reason reason, SceneRecovery.Policy policy) {
        SceneRecovery.Action action = policy.actionFor(reason, role.participant.role());
        if (action == SceneRecovery.Action.IGNORE) {
            if (reason == SceneRecovery.Reason.TELEPORT && role.entity != null) {
                role.lastExpectedPos = role.entity.position();
            }
            return true;
        }
        if (action == SceneRecovery.Action.HOLD_VISUAL_POSE) {
            enterVisualOnlyInternal(role);
            fireRecoveryEvent(reason, role.participant.role(), role.entity, null, false);
            return true;
        }
        if (action == SceneRecovery.Action.DETACH_ROLE) {
            Vec3 restored = detachRoleInternal(role, reason, reason != SceneRecovery.Reason.TELEPORT);
            fireRecoveryEvent(reason, role.participant.role(), role.entity, restored, false);
            return true;
        }
        triggerRecovery(reason, role.participant.role(), role.entity, reason != SceneRecovery.Reason.TELEPORT);
        return false;
    }

    private void triggerRecovery(SceneRecovery.Reason reason, String roleName, Entity affected, boolean restoreSafe) {
        Vec3 restored = null;
        if (restoreSafe && options.advanced().recoveryPolicy().restoreSafePosition()) {
            for (Role role : roles.values()) {
                if (role.detached || !role.driven() || role.entity == null) continue;
                if (reason == SceneRecovery.Reason.TELEPORT && role.entity == affected) continue;
                Vec3 safe = tryRestoreSafePosition(role);
                if (role.entity == affected) restored = safe;
            }
        }
        finish(State.CANCELLED, false);
        SceneEvents.emit(SceneEvents.Type.RECOVERED, this, level.getGameTime(), seconds, reason.name());
        fireRecoveryEvent(reason, roleName, affected, restored, true);
    }

    private void enterVisualOnlyInternal(Role role) {
        if (role.visualOnly || role.detached) return;
        role.visualOnly = true;
        role.releaseControls();
        forceNextBroadcast = true;
    }

    private Vec3 detachRoleInternal(Role role, SceneRecovery.Reason reason, boolean allowSafeRestore) {
        boolean wasVisualOnly = role.visualOnly;
        role.visualOnly = false;
        role.detached = true;
        role.releaseControls();
        forceNextBroadcast = true;
        Vec3 restored = null;
        if (!wasVisualOnly && allowSafeRestore && options.advanced().recoveryPolicy().restoreSafePosition()
                && role.driven() && role.entity != null && reason != SceneRecovery.Reason.DEATH) {
            restored = tryRestoreSafePosition(role);
        }
        return restored;
    }

    private Vec3 tryRestoreSafePosition(Role role) {
        Entity entity = role.entity;
        if (entity == null || !entity.isAlive() || entity.isRemoved() || entity.level() != level) return null;
        Vec3 cur = entity.position();
        Vec3 safe = SafePositionResolver.findSafePosition(entity, cur, role.lastSafePos);
        if (safe != null && safe.distanceToSqr(cur) > 1e-6) {
            entity.setPos(safe);
            entity.setDeltaMovement(Vec3.ZERO);
            if (entity instanceof ServerPlayer player) player.connection.resetPosition();
            return safe;
        }
        return null;
    }

    private void fireRecoveryEvent(SceneRecovery.Reason reason, String roleName, Entity affected,
                                   Vec3 restoredPos, boolean cancelled) {
        try {
            options.advanced().recoveryHandler().accept(
                    new SceneRecovery.Event(this, reason, roleName, affected, restoredPos, cancelled));
        } catch (RuntimeException error) {
            LOGGER.error("Recovery callback failed for {} ({})", definition.id(), reason, error);
        }
    }

    void handlePlayerEvent(ServerPlayer player, SceneRecovery.Reason reason) {
        if (closed()) return;
        viewers.remove(player);
        latencyTracker.remove(player.getUUID());
        deltaCodec.resetViewer(player.getUUID());
        if (subject.entity() == player) {
            triggerRecovery(reason, null, player, reason == SceneRecovery.Reason.DISCONNECT);
            return;
        }
        for (Role role : roles.values()) {
            if (role.entity == player && !role.detached && !role.visualOnly) {
                handleRoleAnomaly(role, reason, options.advanced().recoveryPolicy());
                return;
            }
        }
    }

    void handleEntityLifecycleEvent(Entity entity, SceneRecovery.Reason reason) {
        if (closed() || entity == null) return;
        if (subject.entity() == entity) {
            triggerRecovery(reason, null, entity, reason != SceneRecovery.Reason.TELEPORT);
            return;
        }
        for (Role role : roles.values()) {
            if (role.entity == entity && !role.detached && !role.visualOnly) {
                handleRoleAnomaly(role, reason, options.advanced().recoveryPolicy());
                return;
            }
        }
    }

    void handleChunkUnload(ServerLevel unloadedLevel, ChunkPos chunkPos) {
        if (closed() || unloadedLevel != level) return;
        if (subject.entity() != null && subject.entity().chunkPosition().equals(chunkPos)) {
            triggerRecovery(SceneRecovery.Reason.CHUNK_UNLOAD, null, subject.entity(), true);
            return;
        }
        for (Role role : roles.values()) {
            if (!role.detached && !role.visualOnly && role.entity != null && role.entity.chunkPosition().equals(chunkPos)) {
                if (!handleRoleAnomaly(role, SceneRecovery.Reason.CHUNK_UNLOAD, options.advanced().recoveryPolicy())) return;
            }
        }
    }

    private double resolveLocalTimeScale() {
        double scale = localPlaybackRate;
        ToDoubleFunction<SceneHandle> provider = timeScaleProvider;
        if (provider != null && scale > 0.0) {
            try {
                double dynamic = provider.applyAsDouble(this);
                if (Double.isFinite(dynamic) && dynamic >= 0.0) {
                    scale *= Math.min(TickRateClock.MAX_TIME_SCALE, dynamic);
                }
            } catch (RuntimeException error) {
                LOGGER.error("Time scale provider failed for {}", definition.id(), error);
            }
        }
        return Math.max(0.0, Math.min(TickRateClock.MAX_TIME_SCALE, scale));
    }

    private void tickScene() {
        // A05: Host TickRate + per-scene local time-scale progression
        float tickRate = TickRateCompat.tickRate(level);
        boolean frozen = TickRateCompat.isFrozen(level);
        boolean stepping = TickRateCompat.isSteppingForward(level);
        double activeLocalScale = resolveLocalTimeScale();
        int transition = branchDepth == 0 ? subject.transitionTicks() : 0;

        boolean approaching;
        double blend;
        double dtSeconds = 0.0;
        if (transitionElapsedTicks < transition) {
            approaching = true;
            blend = transition == 0 ? 1.0 : Math.min(1.0, transitionElapsedTicks / transition);
            clock.previewEffectiveRate(tickRate, frozen, stepping, activeLocalScale);
            if ((!frozen || stepping || options.advanced().clockMode() == TickRateClock.Mode.GAME_TICK)
                    && activeLocalScale > 0.0) {
                transitionElapsedTicks += activeLocalScale;
            }
            seconds = startOffsetSeconds;
        } else {
            approaching = false;
            blend = 1.0;
            if (!resetFramePending) {
                dtSeconds = clock.advance(tickRate, frozen, stepping, System.nanoTime(), activeLocalScale);
            } else {
                resetFramePending = false;
                clock.reset(startOffsetSeconds, System.nanoTime());
                clock.previewEffectiveRate(tickRate, frozen, stepping, activeLocalScale);
            }
            seconds = Math.min(definition.length(), clock.elapsedSeconds());
        }

        // A13: Update moving reference frame tracker (vehicles, Create contraptions, VS2 ships)
        if (subject.entity() != null) {
            WorldFrameRegistry.ReferenceFrame sampledFrame = WorldFrameRegistry.resolve(
                    level, subject.entity(), subject.entity().position());
            this.activeWorldFrame = movingFrameTracker.update(sampledFrame, dtSeconds > 0.0 ? dtSeconds : 0.05);
        }

        List<BoneTrack.Pose> poses = new ArrayList<>(roles.size());
        Map<String, Vec3> rolePositions = new LinkedHashMap<>(roles.size());
        Map<String, BoneTrack.Pose> historySnapshot = new LinkedHashMap<>(roles.size());
        long detachedMask = 0L;
        boolean anyPathBlocked = false;
        boolean anyHazardAhead = false;
        WorldMotionCorrector.Policy motionPolicy = options.advanced().worldMotion();

        for (Role role : roles.values()) {
            if (role.detached) {
                detachedMask |= (1L << role.index);
                BoneTrack.Pose actual = role.entity != null
                        ? new BoneTrack.Pose(role.entity.position(), new Vec3(0, role.entity.getYRot(), 0), BoneTrack.UNIT_SCALE)
                        : role.initial;
                poses.add(actual);
                rolePositions.put(role.participant.role(), actual.position());
                historySnapshot.put(role.participant.role(), actual);
                continue;
            }
            if (role.visualOnly) {
                BoneTrack.Pose target = role.sample(seconds);
                if (motionPolicy.enabled() && motionPolicy.stepUpSlabsAndStairs() && role.terrainLiftY != 0.0) {
                    target = new BoneTrack.Pose(target.position().add(0.0, role.terrainLiftY, 0.0),
                            target.rotation(), target.scale());
                }
                poses.add(target);
                rolePositions.put(role.participant.role(), target.position());
                historySnapshot.put(role.participant.role(), target);
                continue;
            }
            BoneTrack.Pose target = role.sample(seconds);
            BoneTrack.Pose pose = target;
            if (role.driven()) {
                if (approaching) pose = role.initial.lerp(target, blend);
                boolean aligning = !alignment.containsKey(role.participant.role());
                MotionWarp.CollisionPolicy warpCol = role.warpCollisionPolicy(seconds);
                if (aligning && options.checkApproachPath() && !role.hasStartWarp()
                        && !SceneCollision.canApproach(role.entity, role.entity.position(), pose.position())) {
                    finishAlignment(role, AlignmentResult.Status.BLOCKED, target.position());
                    finish(State.CANCELLED, false);
                    return;
                }
                if (warpCol == MotionWarp.CollisionPolicy.ABORT_BLOCKED
                        && !SceneCollision.canApproach(role.entity, role.entity.position(), pose.position())) {
                    anyPathBlocked = true;
                    if (replanner == null || !replanner.enabled()) {
                        finishAlignment(role, AlignmentResult.Status.BLOCKED, target.position());
                        finish(State.CANCELLED, false);
                        return;
                    }
                }
                if (warpCol == MotionWarp.CollisionPolicy.SLIDE) {
                    Vec3 slid = SceneCollision.resolveStepAndSlide(role.entity, role.entity.position(), pose.position(),
                            0.6, 0.75, options.advanced().groundSnap());
                    pose = new BoneTrack.Pose(slid, pose.rotation(), pose.scale());
                } else if (warpCol == MotionWarp.CollisionPolicy.DETOUR) {
                    DynamicPathReplanner.PathResult detour = DynamicPathReplanner.solveStep(
                            level, role.entity, role.entity.position(), pose.position(), 0.65, true);
                    if (detour.blocked()) anyPathBlocked = true;
                    pose = new BoneTrack.Pose(detour.nextPosition(), pose.rotation(), pose.scale());
                } else if (options.advanced().groundSnap() && !motionPolicy.enabled()) {
                    Vec3 snapped = SceneCollision.resolveStepAndSlide(role.entity, role.entity.position(), pose.position(),
                            0.6, 0.75, true);
                    pose = new BoneTrack.Pose(snapped, pose.rotation(), pose.scale());
                }
                // A10/A11/A14: World-aware VoxelShape, ceiling, fluid, cliff, and bystander motion correction
                if (motionPolicy.enabled()) {
                    Vec3 authoredPos = pose.position();
                    Vec3 terrainDesired = motionPolicy.stepUpSlabsAndStairs()
                            ? authoredPos.add(0.0, role.terrainLiftY, 0.0) : authoredPos;
                    WorldMotionCorrector.Result corrected = WorldMotionCorrector.correctStep(
                            level, role.entity, role.entity.position(), terrainDesired, entities, motionPolicy);
                    if (motionPolicy.stepUpSlabsAndStairs()) {
                        role.terrainLiftY = corrected.adjustedPosition().y - authoredPos.y;
                    }
                    pose = new BoneTrack.Pose(corrected.adjustedPosition(), pose.rotation(), pose.scale());
                    if (corrected.adjustments().contains(WorldMotionCorrector.Adjustment.HAZARD_AVOIDED)
                            || corrected.adjustments().contains(WorldMotionCorrector.Adjustment.CLIFF_CLAMPED)) {
                        anyHazardAhead = true;
                    }
                    if (corrected.adjustments().contains(WorldMotionCorrector.Adjustment.CEILING_CLAMPED)) {
                        anyPathBlocked = true;
                    }
                }
                if (role.entity instanceof ServerPlayer && !pose.position().equals(role.entity.position())) {
                    role.movedPlayer = true;
                }
                move(role.entity, pose);
                role.lastExpectedPos = role.entity.position();
                if (SceneCollision.isFreeAt(role.entity, role.lastExpectedPos)) {
                    role.lastSafePos = role.lastExpectedPos;
                }
                if (aligning && !approaching) {
                    finishAlignment(role, AlignmentResult.Status.ALIGNED, target.position());
                    deliverAlignment(role.participant.role());
                    if (closed()) return;
                }
            }
            poses.add(pose);
            rolePositions.put(role.participant.role(), pose.position());
            historySnapshot.put(role.participant.role(), pose);
        }

        // A04: Record authoritative server pose history for finite-horizon latency rewind
        poseHistory.record(level.getGameTime(), seconds, historySnapshot);

        if (!approaching) {
            state = State.PLAYING;
            while (marker < definition.markers().size() && definition.markers().get(marker).seconds() <= seconds) {
                int idx = marker++;
                var event = definition.markers().get(idx);
                // A02: Authoritative idempotent marker execution
                boolean claimed = eventLedger.tryClaim(AuthoritativeEventLedger.CueKind.MARKER, idx, event.seconds());
                SceneDiagnostics.recordAuthoritativeEvent(claimed);
                if (!claimed) continue;
                executeTimelineMolang(event.instruction());
                options.marker().accept(new PlaybackOptions.Marker(this, event.instruction(), event.seconds()));
                SceneEvents.emit(SceneEvents.Type.MARKER_FIRED, this, level.getGameTime(), event.seconds(), event.instruction());
                if (closed()) return;
                SceneRecovery.Policy markerRecovery = options.advanced().recoveryPolicy();
                for (Role r : roles.values()) {
                    if (r.visualOnly && !r.detached
                            && markerRecovery.shouldReleaseVisualPose(r.participant.role(), event.instruction())) {
                        detachRoleInternal(r, SceneRecovery.Reason.DEATH, false);
                    }
                }
                if (stateMachineRuntime != null) {
                    var smCtx = new SceneBranch.Context(this, definition.id(), seconds, event.instruction(), sceneMolangContext());
                    if (applyStateMachineDecision(stateMachineRuntime.onMarker(
                            event.instruction(), seconds, smCtx, options.advanced().branchConditions()))) return;
                }
                if (tryMarkerBranch(event.instruction())) return;
            }
            effects.dispatch(level, this, definition, options, subject.nativePlayback(), seconds,
                    () -> subject.frame().get().position(), subject.entity(),
                    role -> rolePositions.getOrDefault(role, subject.frame().get().position()),
                    role -> {
                        Role value = roles.get(role);
                        return value == null || value.detached ? null : value.entity;
                    }, this::closed, molangVars, eventLedger);
            if (closed()) return;
            if (stateMachineRuntime != null) {
                var smCtx = new SceneBranch.Context(this, definition.id(), seconds, null, sceneMolangContext());
                if (applyStateMachineDecision(stateMachineRuntime.tick(
                        dtSeconds, seconds, smCtx, options.advanced().branchConditions()))) return;
            }
            if (tryWindowBranch()) return;
            // A12: Mid-scene dynamic replanning if path blocked, hazard encountered, or better candidate emerges
            if (replanner != null && replanner.enabled() && tryDynamicReplan(anyPathBlocked, anyHazardAhead)) return;
        }

        // Detect synchronous role death triggered inside marker/effect callbacks on this same tick
        // so HOLD_VISUAL_POSE activates with zero 1-tick death-tilt flash on the client.
        SceneRecovery.Policy postTickRecovery = options.advanced().recoveryPolicy();
        for (Role r : roles.values()) {
            if (!r.detached && !r.visualOnly && r.entity != null && !r.entity.isAlive()) {
                if (!handleRoleAnomaly(r, SceneRecovery.Reason.DEATH, postTickRecovery)) return;
            }
        }
        long finalDetachedMask = 0L;
        long finalVisualOnlyMask = 0L;
        for (Role r : roles.values()) {
            if (r.detached) finalDetachedMask |= (1L << r.index);
            else if (r.visualOnly) finalVisualOnlyMask |= (1L << r.index);
        }

        boolean isEnd = !approaching && seconds >= definition.length();
        // Re-sample live effective rate after marker/effect/FSM callbacks so same-tick slow-mo or hitstop
        // reaches clients immediately without 1-tick overshoot.
        float livePublishRate = clock.previewEffectiveRate(tickRate, frozen, stepping, resolveLocalTimeScale());
        publish(seconds, approaching, poses, finalDetachedMask, finalVisualOnlyMask, livePublishRate,
                isEnd || forceNextBroadcast || stepping);
        forceNextBroadcast = false;
        finalFrame = isEnd;
    }

    private boolean tryDynamicReplan(boolean pathBlocked, boolean hazardAhead) {
        Entity actor = subject.entity();
        Entity target = null;
        for (Role r : roles.values()) {
            if (!r.detached && r.entity != null && r.entity != actor) {
                target = r.entity;
                break;
            }
        }
        if (actor == null || target == null) return false;
        ScenePlanner.Decision decision = replanner.evaluate(
                level, actor, target, definition.id(), seconds, pathBlocked, hazardAhead);
        if (!decision.shouldSwitch() || decision.targetScene() == null) return false;
        SceneEvents.emit(SceneEvents.Type.REPLANNED, this, level.getGameTime(), seconds,
                decision.reason() + " -> " + decision.targetScene());
        performBranch(decision.targetScene(), "replan:" + decision.reason(),
                new SceneBranch.Transition(replanner.plan().crossfadeSeconds(), SceneBlend.Curve.SMOOTHSTEP,
                        0.0, true, true, null, null));
        return true;
    }

    private void executeTimelineMolang(String instruction) {
        if (!MolangExpression.looksLikeTimelineScript(instruction)) return;
        try {
            MolangExpression.parse(instruction).evaluate(sceneMolangContext());
        } catch (RuntimeException ignored) {}
    }

    private MolangContext sceneMolangContext() {
        return MolangContext.of(level, subject.entity(), null, seconds, definition.length(), 0.0F, molangVars);
    }

    private boolean tryMarkerBranch(String instruction) {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), seconds, instruction, sceneMolangContext());
        SceneBranch.Rule match = BranchEvaluator.selectMarkerBranch(
                definition.branches(), instruction, ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeRuleBranch(match);
        return true;
    }

    private boolean tryWindowBranch() {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), seconds, null, sceneMolangContext());
        SceneBranch.Rule match = BranchEvaluator.selectWindowBranch(
                definition.branches(), seconds, ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeRuleBranch(match);
        return true;
    }

    private boolean tryEndBranch() {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), seconds, null, sceneMolangContext());
        SceneBranch.Rule match = BranchEvaluator.selectEndBranch(
                definition.branches(), ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeRuleBranch(match);
        return true;
    }

    private void executeRuleBranch(SceneBranch.Rule rule) {
        SceneId targetId = rule.resolveTarget(definition.id());
        var transition = new SceneBranch.Transition(rule.blendSeconds(), SceneBlend.Curve.SMOOTHSTEP, 0.0,
                rule.inheritBindings(), rule.inheritWarpTargets(), null, null);
        performBranch(targetId, rule.id(), transition);
    }

    private void performBranch(SceneId targetId, String branchId, SceneBranch.Transition transition) {
        if (closed()) throw new IllegalStateException("Cannot branch a closed scene");
        if (branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) {
            throw new IllegalStateException("Exceeded maximum scene branch depth (" + BranchEvaluator.MAX_BRANCH_DEPTH + ")");
        }
        SceneDefinition nextDef = SceneAssets.server(targetId);
        SceneId prevId = definition.id();
        branchDepth++;
        eventLedger.advanceEpoch();

        Map<String, Object> nextBindings = new LinkedHashMap<>();
        if (transition.inheritBindings()) {
            for (var p : nextDef.participants()) {
                if (bindings.containsKey(p.role())) nextBindings.put(p.role(), bindings.get(p.role()));
            }
        }
        if (!transition.inheritWarpTargets()) {
            dynamicAnchors.clear();
            dynamicAnchors.putAll(options.advanced().anchorProviders());
        }

        // Release leases for roles dropped in the next scene; keep leases seamlessly for continuing roles.
        Set<String> nextRoleNames = new HashSet<>();
        for (var p : nextDef.participants()) nextRoleNames.add(p.role());
        for (Role oldRole : roles.values()) {
            if (!nextRoleNames.contains(oldRole.participant.role())) oldRole.releaseControls();
        }

        // Handle optional native subject animation switch.
        if (transition.playNextPrimary() != null) {
            if (activePrimaryStop != null) activePrimaryStop.run();
            transition.playNextPrimary().run();
            activePrimaryStop = transition.stopNextPrimary() != null ? transition.stopNextPrimary() : () -> {};
        } else if (options.advanced().branchSubjectSwitcher() != null) {
            if (activePrimaryStop != null) activePrimaryStop.run();
            Runnable nextStop = options.advanced().branchSubjectSwitcher().onBranch(targetId, transition);
            activePrimaryStop = nextStop != null ? nextStop : () -> {};
        }

        this.definition = nextDef;
        this.bindings.clear();
        this.bindings.putAll(nextBindings);
        var oldRoles = new LinkedHashMap<>(roles);
        this.roles.clear();
        var wire = new ArrayList<ScenePacket.Role>(nextDef.participants().size());
        int idx = 0;
        for (var p : nextDef.participants()) {
            Object instance = nextBindings.get(p.role());
            Entity entity = instance instanceof Entity e ? e : null;
            Role prev = oldRoles.get(p.role());
            Role role = new Role(idx++, p, entity, prev);
            if (prev == null) role.acquireControls();
            roles.put(p.role(), role);
            wire.add(new ScenePacket.Role(entity == null ? -1 : entity.getId(),
                    instance instanceof ItemStack item ? item.copy() : null,
                    instance instanceof BlockState block ? block : null,
                    role.driven(), initialBindings.boneMappings().getOrDefault(p.role(), Map.of())));
        }

        this.startTick = level.getGameTime();
        this.transitionElapsedTicks = 0.0;
        this.startOffsetSeconds = Math.min(nextDef.length(), transition.startAtSeconds());
        this.clock.reset(this.startOffsetSeconds, System.nanoTime());
        this.resetFramePending = true;
        this.seconds = this.startOffsetSeconds;
        this.marker = 0;
        this.finalFrame = false;
        this.effects.reset();
        this.deltaCodec.clear();
        this.startPacket = createStartPacket(nextDef, wire);
        this.pendingBranch = new ScenePacket.Branch(targetId, transition.blendSeconds(), transition.curve(),
                subject.nativePlayback(), wire, effectiveBlend(nextDef));
        this.forceNextBroadcast = true;

        SceneEvents.emit(SceneEvents.Type.BRANCHED, this, level.getGameTime(), seconds, prevId + " -> " + targetId);
        try {
            options.advanced().branchHandler().accept(
                    new SceneBranch.Event(this, prevId, targetId, branchId, transition.blendSeconds()));
        } catch (RuntimeException error) {
            LOGGER.error("Branch callback failed for {} -> {}", prevId, targetId, error);
        }
        tickScene();
    }

    /** Safely migrates or aborts this active scene when server definitions reload (A19). */
    void migrateOnReload(Map<SceneId, SceneDefinition> updatedDefinitions) {
        if (closed()) return;
        SceneDefinition updated = updatedDefinitions.get(definition.id());
        SceneReloadMigrator.Plan plan = SceneReloadMigrator.plan(definition, updated, seconds);
        if (!plan.canMigrateInPlace()) {
            LOGGER.warn("Stopping active scene {} on reload: {}", definition.id(), plan.reason());
            SceneDiagnostics.recordReloadOutcome(false);
            finish(State.CANCELLED, false);
            return;
        }
        if (plan.compatibility() == SceneReloadMigrator.Compatibility.UNCHANGED) {
            return;
        }
        this.definition = plan.targetDefinition();
        this.seconds = plan.migratedSeconds();
        this.clock.reset(this.seconds, System.nanoTime());
        this.marker = plan.migratedMarkerIndex();
        this.effects.seek(this.definition, this.seconds);
        this.finalFrame = plan.shouldFinishImmediately();

        var oldRoles = new LinkedHashMap<>(roles);
        this.roles.clear();
        var wire = new ArrayList<ScenePacket.Role>(definition.participants().size());
        int idx = 0;
        for (var p : definition.participants()) {
            Object instance = bindings.get(p.role());
            Entity entity = instance instanceof Entity e ? e : null;
            Role prev = oldRoles.get(p.role());
            Role migrated = new Role(idx++, p, entity, prev);
            roles.put(p.role(), migrated);
            wire.add(new ScenePacket.Role(entity == null ? -1 : entity.getId(),
                    instance instanceof ItemStack item ? item.copy() : null,
                    instance instanceof BlockState block ? block : null,
                    migrated.driven(), initialBindings.boneMappings().getOrDefault(p.role(), Map.of())));
        }
        this.startPacket = createStartPacket(definition, wire);
        this.pendingBranch = new ScenePacket.Branch(definition.id(), 0.0, SceneBlend.Curve.LINEAR,
                subject.nativePlayback(), wire, effectiveBlend(definition));
        this.deltaCodec.clear();
        this.forceNextBroadcast = true;
        SceneDiagnostics.recordReloadOutcome(true);
        SceneEvents.emit(SceneEvents.Type.MIGRATED, this, level.getGameTime(), seconds, plan.reason());
    }

    private void publish(double frameSeconds, boolean approaching, List<BoneTrack.Pose> poses,
                         long detachedMask, long visualOnlyMask, float playbackRate, boolean forceAll) {
        sequence++;
        long gameTime = level.getGameTime();
        ScenePacket.Branch branchPayload = pendingBranch;
        pendingBranch = null;
        List<BoneTrack.Pose> quantized = DeltaFrameCodec.quantize(poses);

        viewers.removeIf(player -> {
            boolean gone = !level.players().contains(player);
            if (gone) deltaCodec.resetViewer(player.getUUID());
            return gone;
        });

        int epoch = eventLedger.epoch();
        ScenePacket.Frame latestFrame = null;
        for (ServerPlayer player : level.players()) {
            if (!transport.available(player)) continue;
            boolean joined = viewers.add(player);
            short oneWayMs = latencyTracker.sampleOneWayMs(player);
            var frame = new ScenePacket.Frame(frameSeconds, approaching, quantized, sequence, gameTime,
                    oneWayMs, playbackRate, detachedMask, epoch, visualOnlyMask);
            latestFrame = frame;

            if (joined) {
                deltaCodec.shouldTransmit(player.getUUID(), frame, true);
                sendFullLateJoinState(player, frame);
                SceneDiagnostics.recordFrameSent();
            } else if (branchPayload != null) {
                deltaCodec.shouldTransmit(player.getUUID(), frame, true);
                transport.send(player, ScenePacket.branch(id, branchPayload, frame));
                SceneDiagnostics.recordFrameSent();
            } else if (deltaCodec.shouldTransmit(player.getUUID(), frame, forceAll)) {
                transport.send(player, new ScenePacket(id, null, frame));
                SceneDiagnostics.recordFrameSent();
            } else {
                SceneDiagnostics.recordFrameSuppressed();
            }
        }
        if (latestFrame != null) {
            this.lastBroadcastFrame = latestFrame;
        }
    }

    /** Sends complete initial scene state + active virtual props to a newly-tracking or late-joining viewer (A06). */
    private void sendFullLateJoinState(ServerPlayer player, ScenePacket.Frame frame) {
        transport.send(player, new ScenePacket(id, startPacket, frame));
        if (!propManager.isEmpty()) {
            for (ScenePropManager.ActiveProp prop : propManager.all()) {
                SceneProp.Spec spec = prop.spec();
                transport.send(player, ScenePacket.mutateProp(id, new ScenePacket.PropMutation(
                        SceneProp.OpType.SPAWN, spec.id(), spec.item(), spec.block(),
                        prop.attachRole(), prop.attachSocket(), spec.localOffsetPx(),
                        spec.localRotationDeg(), spec.scale(), 0.0)));
            }
        }
    }

    /** Immediately synchronizes a late-joining viewer who just started tracking a participating entity (A06). */
    void syncViewerNow(ServerPlayer player) {
        if (closed() || player == null || !transport.available(player) || lastBroadcastFrame == null) return;
        if (viewers.add(player)) {
            short oneWayMs = latencyTracker.sampleOneWayMs(player);
            var frame = new ScenePacket.Frame(lastBroadcastFrame.seconds(), lastBroadcastFrame.approaching(),
                    lastBroadcastFrame.poses(), lastBroadcastFrame.sequence(), level.getGameTime(),
                    oneWayMs, lastBroadcastFrame.playbackRate(), lastBroadcastFrame.detachedMask(),
                    Math.max(lastBroadcastFrame.epoch(), eventLedger.epoch()),
                    lastBroadcastFrame.visualOnlyMask());
            deltaCodec.shouldTransmit(player.getUUID(), frame, true);
            sendFullLateJoinState(player, frame);
            SceneDiagnostics.recordFrameSent();
        }
    }

    boolean involvesEntity(Entity entity) {
        return entity != null && entities.contains(entity);
    }

    private static void move(Entity entity, BoneTrack.Pose pose) {
        // A20: Drive Display entities (BlockDisplay/ItemDisplay/TextDisplay) with native Transformation!
        if (DisplayEntityDriver.applyPose(entity, pose)) {
            return;
        }
        entity.setPos(pose.position());
        entity.setDeltaMovement(Vec3.ZERO);
        if (entity instanceof ServerPlayer player) {
            player.connection.resetPosition();
        } else {
            float yaw = (float) pose.rotation().y;
            entity.setYRot(yaw);
            if (entity instanceof LivingEntity living) {
                living.setYBodyRot(yaw);
                living.setYHeadRot(yaw);
            }
        }
    }

    private boolean valid(Entity entity) {
        return entity.isAlive() && !entity.isRemoved() && entity.level() == level;
    }

    private void finishAlignment(Role role, AlignmentResult.Status status, Vec3 target) {
        alignment.put(role.participant.role(), new AlignmentResult(role.participant.role(), status,
                role.initial.position(), target, role.entity.position()));
    }

    private void deliverAlignment(String role) {
        if (!alignmentNotified.add(role)) return;
        try {
            options.alignment().accept(alignment.get(role));
        } catch (RuntimeException error) {
            LOGGER.error("Alignment callback failed for {} role {}", definition.id(), role, error);
        }
    }

    private void finish(State terminal, boolean naturalEnd) {
        if (closed()) return;
        state = terminal;
        try {
            if (primaryStarted && activePrimaryStop != null) activePrimaryStop.run();
        } catch (RuntimeException error) {
            LOGGER.error("Could not release primary animation {}", definition.id(), error);
        }
        for (Role role : roles.values()) role.releaseControls();
        for (int index = subjectLeases.size() - 1; index >= 0; index--) {
            try {
                subjectLeases.get(index).close();
            } catch (RuntimeException error) {
                LOGGER.error("Could not release subject controls for {}", definition.id(), error);
            }
        }
        subjectLeases.clear();
        for (int index = combatRestores.size() - 1; index >= 0; index--) {
            try {
                combatRestores.get(index).run();
            } catch (RuntimeException error) {
                LOGGER.error("Could not restore combat bridge state for {}", definition.id(), error);
            }
        }
        combatRestores.clear();
        propManager.clear();

        SceneBlend.Config blend = effectiveBlend(definition);
        boolean allowBlendOut = blend.outMode() == SceneBlend.OutMode.POST_RELEASE && blend.out().active()
                && (naturalEnd || terminal == State.CANCELLED);
        ScenePacket.Stop stopPayload = allowBlendOut
                ? new ScenePacket.Stop(true, blend.out().seconds(), blend.out().curve())
                : ScenePacket.Stop.IMMEDIATE;
        for (ServerPlayer player : viewers) {
            if (transport.available(player)) transport.send(player, ScenePacket.stop(id, stopPayload));
        }
        // A remote client can still have a pre-stop movement packet in flight. Use vanilla's
        // position acknowledgement after the stop so it cannot undo the last driven pose.
        if (naturalEnd && finalFrame && options.lockDrivenMovement()) {
            for (Role role : roles.values()) {
                if (role.movedPlayer && !role.detached && !role.visualOnly && role.driven()
                        && role.entity instanceof ServerPlayer player && valid(player) && !player.isPassenger()
                        && player.position().equals(role.lastExpectedPos) && !AnimationControls.state(player).movement()
                        && transport.available(player)) {
                    PlayerPositionSync.confirm(player);
                }
            }
        }
        viewers.clear();
        latencyTracker.clear();
        deltaCodec.clear();
        if (terminal == State.CANCELLED) {
            for (Role role : roles.values()) {
                if (!role.driven() || role.detached) continue;
                var result = alignment.get(role.participant.role());
                if (result == null) {
                    finishAlignment(role, AlignmentResult.Status.CANCELLED, role.sample(0).position());
                    result = alignment.get(role.participant.role());
                }
                if (!result.aligned()) deliverAlignment(role.participant.role());
            }
        }
        SceneEvents.emit(terminal == State.FINISHED ? SceneEvents.Type.FINISHED : SceneEvents.Type.CANCELLED,
                this, level.getGameTime(), seconds, definition.id().toString());
    }

    private MotionWarp.Target resolveWarpTarget(Role requester, String anchorId) {
        TargetAnchor.Provider provider = dynamicAnchors.get(anchorId);
        TargetAnchor.Spec spec = definition.anchors().get(anchorId);
        Entity targetEntity = null;
        if (spec != null && spec.role() != null) {
            Role targetRole = roles.get(spec.role());
            if (targetRole != null && !targetRole.detached) targetEntity = targetRole.entity;
        }
        if (provider != null) {
            TargetAnchor.Transform provided = provider.resolve(
                    new TargetAnchor.Context(anchorId, requester.participant.role(), requester.entity, targetEntity, seconds));
            if (provided != null) return MotionWarp.Target.fromAnchor(provided);
        }
        if (spec != null) {
            TargetAnchor.Transform resolved = SemanticAnchorResolver.resolve(targetEntity, requester.entity, spec);
            if (resolved != null) return MotionWarp.Target.fromAnchor(resolved);
        }
        // Convenience fallback: allow warp target to reference another role name directly.
        Role directRole = roles.get(anchorId);
        if (directRole != null && !directRole.detached && directRole.entity != null) {
            return MotionWarp.Target.at(directRole.entity.position(), directRole.entity.getYRot());
        }
        return null;
    }

    @Override public State state() { return state; }
    @Override public SceneId sceneId() { return definition.id(); }
    @Override public UUID sessionId() { return id; }
    @Override public Map<String, AlignmentResult> alignmentResults() { return Map.copyOf(alignment); }
    @Override public Object binding(String role) { return bindings.get(role); }
    @Override public void cancel() { finish(State.CANCELLED, false); }
    @Override public SceneLayer.Config layer() { return options.advanced().layer(); }
    @Override public int epoch() { return eventLedger.epoch(); }
    @Override public Set<String> roles() { return Set.copyOf(roles.keySet()); }

    @Override
    public void setPlaybackRate(double rate) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        double validated = TickRateClock.validateTimeScale(rate);
        if (Math.abs(this.localPlaybackRate - validated) > 1.0e-6) {
            this.localPlaybackRate = validated;
            this.clock.setLocalTimeScale(resolveLocalTimeScale());
            this.forceNextBroadcast = true;
        }
    }

    @Override
    public double playbackRate() {
        return localPlaybackRate;
    }

    @Override
    public void setTimeScaleProvider(ToDoubleFunction<SceneHandle> provider) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        this.timeScaleProvider = provider;
        this.clock.setLocalTimeScale(resolveLocalTimeScale());
        this.forceNextBroadcast = true;
    }

    @Override
    public double effectivePlaybackRate() {
        return clock.effectivePlaybackRate();
    }

    @Override
    public Optional<BoneTrack.Pose> sampleRewoundPose(String role, double rewindSeconds) {
        return poseHistory.sampleRoleRewound(role, rewindSeconds);
    }

    int priority() {
        return options.advanced().priority().priority();
    }

    void preempt() {
        if (closed()) return;
        SceneEvents.emit(SceneEvents.Type.PREEMPTED, this, level.getGameTime(), seconds, definition.id().toString());
        triggerRecovery(SceneRecovery.Reason.PREEMPTED, null, subject.entity(), true);
    }

    void handleClientInput(ServerPlayer player, String inputKey, SceneClientPacket.InputAction action) {
        if (closed() || stateMachineRuntime == null) return;
        var decision = stateMachineRuntime.onClientInput(inputKey, action, seconds);
        applyStateMachineDecision(decision);
    }

    private boolean applyStateMachineDecision(SceneStateMachineRuntime.StepDecision decision) {
        if (decision == null || decision.action() == SceneStateMachineRuntime.ActionType.CONTINUE) return false;
        if (decision.resolvedQte() != null) {
            var qte = decision.resolvedQte();
            try {
                options.advanced().qteHandler().accept(new SceneStateMachine.QteEvent(
                        this, stateMachineRuntime.currentState().name(), qte.id(), qte.inputKey(),
                        decision.qteSucceeded(), stateMachineRuntime.qteProgress(qte.id()), qte.targetValue()));
            } catch (RuntimeException error) {
                LOGGER.error("QTE callback failed for {}", definition.id(), error);
            }
        }
        return switch (decision.action()) {
            case CONTINUE -> false;
            case LOOP_RESTART -> {
                eventLedger.advanceEpoch();
                this.startTick = level.getGameTime();
                this.transitionElapsedTicks = 0.0;
                this.startOffsetSeconds = 0.0;
                this.clock.reset(0.0, System.nanoTime());
                this.resetFramePending = true;
                this.seconds = 0.0;
                this.marker = 0;
                this.finalFrame = false;
                this.effects.reset();
                this.forceNextBroadcast = true;
                yield true;
            }
            case TRANSITION -> {
                var target = decision.targetState();
                SceneEvents.emit(SceneEvents.Type.STATE_CHANGED, this, level.getGameTime(), seconds, target.name());
                var transition = new SceneBranch.Transition(decision.crossfadeSeconds(), decision.curve(),
                        decision.resumeSeconds(), true, true, null, null);
                performBranch(target.scene(), "fsm:" + target.name(), transition);
                yield true;
            }
            case FINISH -> {
                finish(State.FINISHED, true);
                yield true;
            }
        };
    }

    @Override
    public void replaceRole(String name, Object newBinding) {
        Role existing = role(name);
        Entity prevEntity = existing.entity;
        existing.releaseControls();
        if (prevEntity != null) entities.remove(prevEntity);

        Entity nextEntity = newBinding instanceof Entity e ? e : null;
        if (nextEntity != null && (!valid(nextEntity) || !entities.add(nextEntity))) {
            throw new IllegalArgumentException("Unavailable or duplicate replacement entity for " + name);
        }
        bindings.put(name, newBinding);
        Role replaced = new Role(existing.index, existing.participant, nextEntity, null);
        replaced.detached = false;
        replaced.acquireControls();
        if (nextEntity != null) combatRestores.add(CombatBridgeRegistry.suspendAll(nextEntity));
        roles.put(name, replaced);
        forceNextBroadcast = true;

        var wireRole = new ScenePacket.Role(
                nextEntity == null ? -1 : nextEntity.getId(),
                newBinding instanceof ItemStack item ? item.copy() : null,
                newBinding instanceof BlockState block ? block : null,
                replaced.driven(),
                initialBindings.boneMappings().getOrDefault(name, Map.of()));
        var packet = ScenePacket.mutateRole(id, new ScenePacket.RoleMutation(name, wireRole));
        for (ServerPlayer viewer : viewers) {
            if (transport.available(viewer)) transport.send(viewer, packet);
        }
        SceneEvents.emit(SceneEvents.Type.ROLE_MUTATED, this, level.getGameTime(), seconds, name);
    }

    @Override
    public void addParticipant(String role, Object binding) {
        replaceRole(role, binding);
    }

    @Override
    public void spawnProp(SceneProp.Spec spec) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        propManager.spawn(spec);
        var packet = ScenePacket.mutateProp(id, new ScenePacket.PropMutation(
                SceneProp.OpType.SPAWN, spec.id(), spec.item(), spec.block(),
                spec.attachRole(), spec.attachSocket(), spec.localOffsetPx(),
                spec.localRotationDeg(), spec.scale(), 0.0));
        for (ServerPlayer viewer : viewers) {
            if (transport.available(viewer)) transport.send(viewer, packet);
        }
        SceneEvents.emit(SceneEvents.Type.PROP_MUTATED, this, level.getGameTime(), seconds, "spawn:" + spec.id());
    }

    @Override
    public void transferProp(SceneProp.Transfer transfer) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        if (!propManager.transfer(transfer, seconds, this::resolveRoleSocket)) return;
        var packet = ScenePacket.mutateProp(id, new ScenePacket.PropMutation(
                SceneProp.OpType.TRANSFER, transfer.propId(), null, null,
                transfer.targetRole(), transfer.targetSocket(), Vec3.ZERO, Vec3.ZERO,
                new Vec3(1, 1, 1), transfer.blendSeconds()));
        for (ServerPlayer viewer : viewers) {
            if (transport.available(viewer)) transport.send(viewer, packet);
        }
        SceneEvents.emit(SceneEvents.Type.PROP_MUTATED, this, level.getGameTime(), seconds,
                "transfer:" + transfer.propId() + "->" + transfer.targetRole());
    }

    @Override
    public void releaseProp(String propId, boolean dropInWorld) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        var removed = propManager.release(propId);
        if (removed == null) return;
        if (dropInWorld && removed.spec().item() != null && !removed.spec().item().isEmpty()) {
            SceneSocket.Transform where = removed.evaluateWorldTransform(seconds, this::resolveRoleSocket);
            Vec3 dropPos = where != null ? where.position() : subject.frame().get().position();
            level.addFreshEntity(new ItemEntity(level, dropPos.x, dropPos.y, dropPos.z, removed.spec().item().copy()));
        }
        var packet = ScenePacket.mutateProp(id, new ScenePacket.PropMutation(
                SceneProp.OpType.RELEASE, propId, null, null, "", "", Vec3.ZERO, Vec3.ZERO, new Vec3(1, 1, 1), 0.0));
        for (ServerPlayer viewer : viewers) {
            if (transport.available(viewer)) transport.send(viewer, packet);
        }
        SceneEvents.emit(SceneEvents.Type.PROP_MUTATED, this, level.getGameTime(), seconds, "release:" + propId);
    }

    @Override
    public void pushInterruptState(String stateName, double crossfadeSeconds, SceneBlend.Curve curve) {
        if (closed() || stateMachineRuntime == null) {
            throw new IllegalStateException("No active state machine on this scene");
        }
        applyStateMachineDecision(stateMachineRuntime.pushInterruptState(stateName, crossfadeSeconds, curve));
    }

    @Override
    public String currentStateName() {
        return stateMachineRuntime == null ? null : stateMachineRuntime.currentState().name();
    }

    private SceneSocket.Transform resolveRoleSocket(String roleName, String socketId) {
        Role target = roles.get(roleName);
        if (target == null || target.detached || target.entity == null) return null;
        return SocketRegistry.resolveEntitySocket(target.entity, socketId, 1.0F);
    }

    @Override
    public void useWorldCoordinates(String name) {
        Role role = role(name);
        SceneSubject.Frame fixed = role.motion.reference();
        role.motion.switchReference(() -> fixed, role.participant.root(), seconds);
        role.carrier = null;
    }

    @Override
    public void follow(String name, Entity carrier) {
        if (!valid(carrier)) throw new IllegalArgumentException("Unavailable scene carrier");
        Role role = role(name);
        if (carrier == role.entity) throw new IllegalArgumentException("A participant cannot follow itself");
        role.motion.switchReference(() -> SceneSubject.Frame.of(carrier), role.participant.root(), seconds);
        role.carrier = carrier;
    }

    @Override
    public void setWarpTarget(String anchorId, MotionWarp.Target target) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        Objects.requireNonNull(anchorId, "anchorId");
        Objects.requireNonNull(target, "target");
        dynamicAnchors.put(anchorId, ctx -> new TargetAnchor.Transform(
                target.position(),
                new org.joml.Quaternionf().rotationY((float) Math.toRadians(-target.yaw())),
                target.yaw(),
                new Vec3(-Math.sin(Math.toRadians(target.yaw())), 0.0, Math.cos(Math.toRadians(target.yaw()))),
                new TargetAnchor.TargetMetrics(target.clearanceRadius() * 2.0, 1.8, 1.62, 1.0, 0.08),
                TargetAnchor.ResolutionTier.EXPLICIT));
    }

    @Override
    public void setAnchorProvider(String anchorId, TargetAnchor.Provider provider) {
        if (closed()) throw new IllegalStateException("The scene has ended");
        Objects.requireNonNull(anchorId, "anchorId");
        Objects.requireNonNull(provider, "provider");
        dynamicAnchors.put(anchorId, provider);
    }

    @Override
    public void branchTo(SceneId target, SceneBranch.Transition transition) {
        performBranch(Objects.requireNonNull(target, "target"), "imperative",
                transition == null ? SceneBranch.Transition.IMMEDIATE : transition);
    }

    @Override
    public void detachRole(String name) {
        Role role = role(name);
        if (!role.detached) {
            Vec3 restored = detachRoleInternal(role, SceneRecovery.Reason.CANCELLED, true);
            fireRecoveryEvent(SceneRecovery.Reason.CANCELLED, name, role.entity, restored, false);
        }
    }

    @Override
    public void setVariable(String name, double value) {
        molangVars.set(name, value);
    }

    @Override
    public double getVariable(String name) {
        return molangVars.get(name);
    }

    private Role role(String name) {
        Role role = roles.get(name);
        if (role == null) throw new IllegalArgumentException("Unknown role " + name);
        if (closed()) throw new IllegalStateException("The scene has ended");
        return role;
    }

    /** A15/A16: Two scenes on the same entity only conflict if their BoneMask/SceneLayer configs conflict! */
    boolean conflicts(ServerScene other) {
        if (closed() || other == null || other.closed()) return false;
        boolean sharesEntity = other.entities.stream().anyMatch(entities::contains);
        if (!sharesEntity) return false;
        return BoneOwnershipArbiter.conflicts(this.layer(), other.layer());
    }

    boolean closed() {
        return state == State.CANCELLED || state == State.FINISHED;
    }

    private final class Role {
        final int index;
        final SceneDefinition.Participant participant;
        final Entity entity;
        final RoleMotion motion;
        final BoneTrack.Pose initial;
        final MotionWarpSolver warpSolver;
        final List<AnimationControls.Lease> leases = new ArrayList<>();
        Entity carrier;
        Vec3 lastExpectedPos;
        Vec3 lastSafePos;
        double terrainLiftY;
        boolean detached;
        boolean visualOnly;
        boolean movedPlayer;

        Role(int index, SceneDefinition.Participant participant, Entity entity, Role previous) {
            this.index = index;
            this.participant = participant;
            this.entity = entity;
            this.carrier = previous != null ? previous.carrier : options.carrier();
            Supplier<SceneSubject.Frame> reference = carrier == null
                    ? (relocatedOriginFrame != null ? () -> relocatedOriginFrame : subject.frame())
                    : () -> SceneSubject.Frame.of(carrier);
            this.motion = new RoleMotion(reference);
            this.initial = entity == null ? motion.sample(participant.root(), 0)
                    : new BoneTrack.Pose(entity.position(), new Vec3(0, entity.getYRot(), 0), BoneTrack.UNIT_SCALE);
            this.lastSafePos = entity != null ? entity.position() : null;
            this.lastExpectedPos = null;
            if (previous != null) {
                this.leases.addAll(previous.leases);
                previous.leases.clear();
                this.detached = previous.detached;
                this.visualOnly = previous.visualOnly;
                this.movedPlayer = previous.movedPlayer;
                this.terrainLiftY = previous.terrainLiftY;
                if (previous.lastSafePos != null) this.lastSafePos = previous.lastSafePos;
            }
            var windows = new ArrayList<MotionWarp.Window>(participant.motionWarping());
            List<MotionWarp.Window> extra = options.advanced().roleWarpWindows().get(participant.role());
            if (extra != null) windows.addAll(extra);
            this.warpSolver = windows.isEmpty() ? null
                    : new MotionWarpSolver(windows, initial, t -> motion.sample(participant.root(), t));
        }

        void acquireControls() {
            if (entity == null || !leases.isEmpty()) return;
            boolean lock = driven() && options.lockDrivenMovement() && layer().mask().controlsRootMotion();
            if (lock || options.lockAttack() || options.lockInteraction()) {
                leases.add(AnimationControls.acquire(entity, new AnimationControls.Options(
                        lock && entity instanceof Mob,
                        lock && entity instanceof ServerPlayer,
                        options.lockAttack(),
                        options.lockInteraction())));
            }
        }

        void releaseControls() {
            for (int i = leases.size() - 1; i >= 0; i--) {
                try {
                    leases.get(i).close();
                } catch (RuntimeException error) {
                    LOGGER.error("Could not release role controls for {} ({})", definition.id(), participant.role(), error);
                }
            }
            leases.clear();
        }

        boolean driven() {
            return entity != null && participant.root() != null && layer().mask().controlsRootMotion();
        }

        boolean hasStartWarp() {
            return warpSolver != null && warpSolver.hasWindows();
        }

        MotionWarp.CollisionPolicy warpCollisionPolicy(double time) {
            return warpSolver == null ? MotionWarp.CollisionPolicy.IGNORE : warpSolver.activeCollisionPolicy(time);
        }

        BoneTrack.Pose sample(double time) {
            if (entity != null && !driven()) {
                return new BoneTrack.Pose(entity.position(), new Vec3(0, entity.getYRot(), 0), BoneTrack.UNIT_SCALE);
            }
            MolangContext mCtx = MolangContext.of(level, entity, participant.role(), time, definition.length(), 0.0F, molangVars);
            if (warpSolver != null && warpSolver.hasWindows()) {
                return warpSolver.solve(time, t -> motion.sample(participant.root(), t, mCtx.withTime(t)),
                        anchorId -> resolveWarpTarget(this, anchorId));
            }
            return motion.sample(participant.root(), time, mCtx);
        }
    }
}
