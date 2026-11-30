package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.AlignmentResult;
import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.scene.anchor.SemanticAnchorResolver;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.branch.BranchEvaluator;
import com.kltyton.interactiveanimation.scene.fsm.SceneStateMachineRuntime;
import com.kltyton.interactiveanimation.scene.network.NetworkLatencyTracker;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import com.kltyton.interactiveanimation.scene.prop.ScenePropManager;
import com.kltyton.interactiveanimation.scene.recovery.SafePositionResolver;
import com.kltyton.interactiveanimation.scene.recovery.SceneRecoveryGuard;
import com.kltyton.interactiveanimation.scene.warp.MotionWarpSolver;
import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.item.ItemEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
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
    private SceneStateMachineRuntime stateMachineRuntime;
    private SceneSubject.Frame relocatedOriginFrame;
    private WorldFrameRegistry.ReferenceFrame activeWorldFrame;

    private SceneDefinition definition;
    private ScenePacket.Start startPacket;
    private long startTick;
    private double startOffsetSeconds;
    private State state = State.APPROACHING;
    private double seconds;
    private int marker;
    private int sequence;
    private int branchDepth;
    private final SceneEffectDispatcher effects = new SceneEffectDispatcher();
    private boolean primaryStarted;
    private Runnable activePrimaryStop;
    private boolean finalFrame;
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
        this.dynamicAnchors.putAll(options.advanced().anchorProviders());
        this.bindings.putAll(bindings.resolve(definition));
        if (subject.entity() != null) {
            entities.add(subject.entity());
            this.activeWorldFrame = WorldFrameRegistry.resolve(level, subject.entity(), subject.entity().position());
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
                options.advanced().predictionId());
    }

    private SceneBlend.Config effectiveBlend(SceneDefinition def) {
        SceneBlend.Config override = options.advanced().blendOverride();
        return override != null ? override : def.blend();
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
                var ctx = new SceneBranch.Context(this, definition.id(), seconds, null);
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
            if (role.detached) continue;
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
        fireRecoveryEvent(reason, roleName, affected, restored, true);
    }

    private Vec3 detachRoleInternal(Role role, SceneRecovery.Reason reason, boolean allowSafeRestore) {
        role.detached = true;
        role.releaseControls();
        Vec3 restored = null;
        if (allowSafeRestore && options.advanced().recoveryPolicy().restoreSafePosition()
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
        if (subject.entity() == player) {
            triggerRecovery(reason, null, player, reason == SceneRecovery.Reason.DISCONNECT);
            return;
        }
        for (Role role : roles.values()) {
            if (role.entity == player && !role.detached) {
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
            if (!role.detached && role.entity != null && role.entity.chunkPosition().equals(chunkPos)) {
                if (!handleRoleAnomaly(role, SceneRecovery.Reason.CHUNK_UNLOAD, options.advanced().recoveryPolicy())) return;
            }
        }
    }

    private void tickScene() {
        long elapsed = Math.max(0, level.getGameTime() - startTick);
        int transition = branchDepth == 0 ? subject.transitionTicks() : 0;
        boolean approaching = elapsed < transition;
        double blend = approaching ? (double) elapsed / transition : 1.0;
        seconds = Math.min(definition.length(), startOffsetSeconds + Math.max(0, elapsed - transition) / 20.0);

        List<BoneTrack.Pose> poses = new ArrayList<>(roles.size());
        Map<String, Vec3> rolePositions = new LinkedHashMap<>(roles.size());
        long detachedMask = 0L;

        for (Role role : roles.values()) {
            if (role.detached) {
                detachedMask |= (1L << role.index);
                BoneTrack.Pose actual = role.entity != null
                        ? new BoneTrack.Pose(role.entity.position(), new Vec3(0, role.entity.getYRot(), 0), BoneTrack.UNIT_SCALE)
                        : role.initial;
                poses.add(actual);
                rolePositions.put(role.participant.role(), actual.position());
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
                    finishAlignment(role, AlignmentResult.Status.BLOCKED, target.position());
                    finish(State.CANCELLED, false);
                    return;
                }
                if (warpCol == MotionWarp.CollisionPolicy.SLIDE) {
                    Vec3 slid = SceneCollision.resolveStepAndSlide(role.entity, role.entity.position(), pose.position(),
                            0.6, 0.75, options.advanced().groundSnap());
                    pose = new BoneTrack.Pose(slid, pose.rotation(), pose.scale());
                } else if (warpCol == MotionWarp.CollisionPolicy.DETOUR) {
                    Vec3 detoured = SceneCollision.resolveDetour(role.entity, role.entity.position(), pose.position(), 0.6);
                    pose = new BoneTrack.Pose(detoured, pose.rotation(), pose.scale());
                } else if (options.advanced().groundSnap()) {
                    Vec3 snapped = SceneCollision.resolveStepAndSlide(role.entity, role.entity.position(), pose.position(),
                            0.6, 0.75, true);
                    pose = new BoneTrack.Pose(snapped, pose.rotation(), pose.scale());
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
        }

        if (!approaching) {
            state = State.PLAYING;
            while (marker < definition.markers().size() && definition.markers().get(marker).seconds() <= seconds) {
                var event = definition.markers().get(marker++);
                executeTimelineMolang(event.instruction());
                options.marker().accept(new PlaybackOptions.Marker(this, event.instruction(), event.seconds()));
                if (closed()) return;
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
                    }, this::closed, molangVars);
            if (closed()) return;
            if (stateMachineRuntime != null) {
                var smCtx = new SceneBranch.Context(this, definition.id(), seconds, null, sceneMolangContext());
                if (applyStateMachineDecision(stateMachineRuntime.tick(
                        0.05, seconds, smCtx, options.advanced().branchConditions()))) return;
            }
            if (tryWindowBranch()) return;
        }

        publish(seconds, approaching, poses, detachedMask);
        finalFrame = !approaching && seconds >= definition.length();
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
        this.startOffsetSeconds = Math.min(nextDef.length(), transition.startAtSeconds());
        this.seconds = this.startOffsetSeconds;
        this.marker = 0;
        this.finalFrame = false;
        this.effects.reset();
        this.startPacket = createStartPacket(nextDef, wire);
        this.pendingBranch = new ScenePacket.Branch(targetId, transition.blendSeconds(), transition.curve(),
                subject.nativePlayback(), wire, effectiveBlend(nextDef));

        try {
            options.advanced().branchHandler().accept(
                    new SceneBranch.Event(this, prevId, targetId, branchId, transition.blendSeconds()));
        } catch (RuntimeException error) {
            LOGGER.error("Branch callback failed for {} -> {}", prevId, targetId, error);
        }
        tickScene();
    }

    private void publish(double frameSeconds, boolean approaching, List<BoneTrack.Pose> poses, long detachedMask) {
        sequence++;
        long gameTime = level.getGameTime();
        ScenePacket.Branch branchPayload = pendingBranch;
        pendingBranch = null;

        viewers.removeIf(player -> !level.players().contains(player));
        for (ServerPlayer player : level.players()) {
            if (!transport.available(player)) continue;
            boolean joined = viewers.add(player);
            short oneWayMs = latencyTracker.sampleOneWayMs(player);
            var frame = new ScenePacket.Frame(frameSeconds, approaching, poses, sequence, gameTime,
                    oneWayMs, 1.0F, detachedMask);
            ScenePacket packet;
            if (joined) {
                packet = new ScenePacket(id, startPacket, frame);
            } else if (branchPayload != null) {
                packet = ScenePacket.branch(id, branchPayload, frame);
            } else {
                packet = new ScenePacket(id, null, frame);
            }
            transport.send(player, packet);
        }
    }

    private static void move(Entity entity, BoneTrack.Pose pose) {
        entity.setPos(pose.position());
        entity.setDeltaMovement(Vec3.ZERO);
        if (entity instanceof ServerPlayer player) {
            player.connection.resetPosition();
        } else {
            entity.setYRot((float) pose.rotation().y);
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
        viewers.clear();
        latencyTracker.clear();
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

    int priority() {
        return options.advanced().priority().priority();
    }

    void preempt() {
        if (closed()) return;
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
                this.startTick = level.getGameTime();
                this.startOffsetSeconds = 0.0;
                this.seconds = 0.0;
                this.marker = 0;
                this.finalFrame = false;
                this.effects.reset();
                yield true;
            }
            case TRANSITION -> {
                var target = decision.targetState();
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
        replaced.acquireControls();
        if (nextEntity != null) combatRestores.add(CombatBridgeRegistry.suspendAll(nextEntity));
        roles.put(name, replaced);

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

    boolean conflicts(ServerScene other) {
        return !closed() && other.entities.stream().anyMatch(entities::contains);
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
        boolean detached;

        Role(int index, SceneDefinition.Participant participant, Entity entity, Role previous) {
            this.index = index;
            this.participant = participant;
            this.entity = entity;
            this.carrier = previous != null ? previous.carrier : options.carrier();
            Supplier<SceneSubject.Frame> reference = carrier == null
                    ? subject.frame()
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
            boolean lock = driven() && options.lockDrivenMovement();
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
            return entity != null && participant.root() != null;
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
