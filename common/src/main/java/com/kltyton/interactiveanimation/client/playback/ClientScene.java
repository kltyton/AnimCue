package com.kltyton.interactiveanimation.client.playback;

import com.kltyton.interactiveanimation.api.AlignmentResult;
import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneLayer;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.client.anchor.ClientAnchorResolver;
import com.kltyton.interactiveanimation.client.render.RenderPoseSnapshot;
import com.kltyton.interactiveanimation.scene.asset.SceneReloadMigrator;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import com.kltyton.interactiveanimation.client.ik.ClientIkEvaluator;
import com.kltyton.interactiveanimation.client.network.ClientTimelineCompensator;
import com.kltyton.interactiveanimation.client.network.PoseErrorSmoother;
import com.kltyton.interactiveanimation.client.network.PoseHistoryBuffer;
import com.kltyton.interactiveanimation.client.render.PlayerPoseOwnership;
import com.kltyton.interactiveanimation.client.socket.ClientSocketResolver;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.blend.PoseSnapshot;
import com.kltyton.interactiveanimation.scene.branch.BranchEvaluator;
import com.kltyton.interactiveanimation.scene.compat.TickRateCompat;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import com.kltyton.interactiveanimation.scene.playback.PalMoreParticleCompat;
import com.kltyton.interactiveanimation.scene.playback.RoleMotion;
import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import com.kltyton.interactiveanimation.scene.playback.SceneEffectDispatcher;
import com.kltyton.interactiveanimation.scene.playback.SceneEffectRegistry;
import com.kltyton.interactiveanimation.scene.prop.ScenePropManager;
import com.kltyton.interactiveanimation.scene.warp.MotionWarpSolver;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class ClientScene implements SceneHandle {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final ClientLevel level;
    private final SceneSubject subject;
    private final PlaybackOptions options;
    private final Bindings initialBindings;
    private final Map<String, Role> roles = new LinkedHashMap<>();
    private final Map<String, AlignmentResult> alignment = new LinkedHashMap<>();
    private final Map<String, BoneTrack> primaryBones = new LinkedHashMap<>();
    private final Set<String> primaryMissing = ClientActor.diagnostics();
    private final Map<String, TargetAnchor.Provider> dynamicAnchors = new HashMap<>();
    private final ScenePropManager propManager = new ScenePropManager();
    private final MolangVariableStore molangVars = new MolangVariableStore();
    private UUID sessionId;

    private SceneDefinition definition;
    private ScenePacket.Start remote;
    private SceneBlend.Config blendConfig;
    private final TickRateClock localClock;
    private double localTransitionTicks;
    private double localPlaybackRate = 1.0;
    private ToDoubleFunction<SceneHandle> timeScaleProvider;
    private boolean localResetFramePending = true;
    private double startOffsetSeconds;
    private State state = State.APPROACHING;
    private ScenePacket.Frame before;
    private ScenePacket.Frame current;
    private final PoseHistoryBuffer history = new PoseHistoryBuffer();
    private final PoseErrorSmoother errorSmoother = new PoseErrorSmoother();
    private ClientTimelineCompensator compensator;
    private int staleTimeoutTicks;
    private int marker;
    private int remoteParticleIndex;
    private int branchDepth;
    private int localEpoch;
    private final SceneEffectDispatcher effects = new SceneEffectDispatcher();
    private Entity controlled;
    private AnimationControls.Lease control;
    private boolean primaryStarted;
    private Runnable activePrimaryStop;
    private boolean finalFrame;
    private Double cameraBasisYaw;

    // Blending & crossfade state
    private boolean postReleaseBlendOut;
    private double prevPostReleaseElapsed;
    private double postReleaseElapsed;
    private double postReleaseDuration;
    private SceneBlend.Curve postReleaseCurve = SceneBlend.Curve.SMOOTHSTEP;
    private final Map<String, PoseSnapshot> outgoingRoleSnapshots = new HashMap<>();
    private double prevCrossfadeElapsed;
    private double crossfadeElapsed;
    private double crossfadeDuration;
    private SceneBlend.Curve crossfadeCurve = SceneBlend.Curve.SMOOTHSTEP;

    ClientScene(ClientLevel level, SceneDefinition definition, SceneSubject subject, Bindings bindings, PlaybackOptions options) {
        this(level, definition, subject, bindings, options, UUID.randomUUID());
    }

    ClientScene(ClientLevel level, SceneDefinition definition, SceneSubject subject, Bindings bindings,
                PlaybackOptions options, UUID sessionId) {
        this.sessionId = sessionId;
        this.level = level;
        this.definition = definition;
        this.subject = subject;
        this.initialBindings = bindings;
        this.options = options;
        this.remote = null;
        this.localClock = new TickRateClock(options.advanced().clockMode(), 0.0);
        this.localPlaybackRate = options.advanced().playbackRate();
        this.timeScaleProvider = options.advanced().timeScaleProvider();
        this.localClock.setLocalTimeScale(this.localPlaybackRate);
        this.activePrimaryStop = subject.stop();
        this.blendConfig = options.advanced().blendOverride() != null ? options.advanced().blendOverride() : definition.blend();
        this.staleTimeoutTicks = options.advanced().recoveryPolicy().clientStaleTimeoutTicks();
        this.dynamicAnchors.putAll(options.advanced().anchorProviders());
        if (!subject.nativePlayback()) readBones(definition.primaryAnimation().getAsJsonObject("bones"), Map.of(), primaryBones, "primary");
        var values = bindings.resolve(definition);
        int index = 0;
        for (var participant : definition.participants()) {
            roles.put(participant.role(), new Role(index++, participant, values.get(participant.role()), -1, false,
                    bindings.boneMappings().getOrDefault(participant.role(), Map.of())));
        }
    }

    ClientScene(ClientLevel level, SceneDefinition definition, ScenePacket.Start remote, ScenePacket.Frame frame) {
        this(level, definition, remote, frame, UUID.randomUUID());
    }

    ClientScene(ClientLevel level, SceneDefinition definition, ScenePacket.Start remote, ScenePacket.Frame frame, UUID sessionId) {
        this.sessionId = sessionId;
        this.level = level;
        this.definition = definition;
        this.remote = remote;
        this.subject = null;
        this.initialBindings = null;
        this.options = null;
        this.localClock = null;
        this.blendConfig = remote.blend() != null && remote.blend().active() ? remote.blend() : definition.blend();
        this.staleTimeoutTicks = remote.clientStaleTimeoutTicks();
        this.compensator = new ClientTimelineCompensator(definition.length(), remote.latencyCompensationScale(),
                ClientTimelineCompensator.DEFAULT_MAX_EXTRAPOLATION, true);
        if (definition.participants().size() != remote.roles().size()) {
            throw new IllegalArgumentException("Client/server role count mismatch");
        }
        var participants = definition.participants();
        for (int index = 0; index < participants.size(); index++) {
            var participant = participants.get(index);
            var binding = remote.roles().get(index);
            Object visual = binding.item() == null ? binding.block() : binding.item();
            roles.put(participant.role(), new Role(index, participant, visual, binding.entityId(),
                    binding.driven(), binding.bones()));
        }
        if (!remote.nativePrimary()) readBones(definition.primaryAnimation().getAsJsonObject("bones"), Map.of(), primaryBones, "primary");
        accept(frame);
    }

    void start() {
        primaryStarted = true;
        try {
            subject.play().run();
            tick(null);
        } catch (RuntimeException error) {
            cancel();
            throw error;
        }
    }

    void accept(ScenePacket.Frame frame) {
        if (postReleaseBlendOut) return;
        if (frame.poses().size() != roles.size()) throw new IllegalArgumentException("Scene snapshot role count mismatch");
        if (remote != null) {
            boolean accepted = history.offer(frame.sequence(), frame.seconds(), frame.approaching(),
                    frame.poses(), frame.detachedMask());
            if (!accepted) return; // Ignore out-of-order / duplicate packet.

            double prevRendered = compensator.renderedSeconds();
            boolean snapped = compensator.onAuthoritativeFrame(frame.sequence(), frame.seconds(), frame.approaching(),
                    frame.oneWayLatencyMs(), frame.playbackRate());
            if (snapped && current != null) {
                for (Role role : roles.values()) {
                    BoneTrack.Pose prevPose = history.sampleRole(role.index, prevRendered, compensator.maxExtrapolationSeconds());
                    BoneTrack.Pose newPose = frame.poses().get(role.index);
                    errorSmoother.recordDiscontinuity(role.index, prevPose, newPose);
                }
            }
            if (current == null) {
                present(frame);
            } else {
                if (frame.epoch() > current.epoch()) {
                    marker = 0;
                    remoteParticleIndex = 0;
                }
                before = current;
                current = frame;
                state = frame.approaching() ? State.APPROACHING : State.PLAYING;
            }
            return;
        }
        present(frame);
    }

    void acceptBranch(SceneDefinition nextDef, ScenePacket.Branch branch, ScenePacket.Frame frame) {
        if (nextDef == null || branch == null || frame == null) return;
        double sampleTime = currentSampleSeconds(0.0F);
        captureOutgoingSnapshots(sampleTime);

        this.definition = nextDef;
        this.blendConfig = branch.blend() != null && branch.blend().active() ? branch.blend() : nextDef.blend();
        this.crossfadeDuration = branch.crossfadeSeconds();
        this.crossfadeCurve = branch.curve();
        this.prevCrossfadeElapsed = 0.0;
        this.crossfadeElapsed = 0.0;
        this.postReleaseBlendOut = false;

        primaryBones.clear();
        if (!branch.nativePrimary()) {
            readBones(nextDef.primaryAnimation().getAsJsonObject("bones"), Map.of(), primaryBones, "primary");
        }
        roles.clear();
        var participants = nextDef.participants();
        for (int index = 0; index < participants.size(); index++) {
            var participant = participants.get(index);
            var binding = branch.roles().get(index);
            Object visual = binding.item() == null ? binding.block() : binding.item();
            roles.put(participant.role(), new Role(index, participant, visual, binding.entityId(),
                    binding.driven(), binding.bones()));
        }
        history.reset();
        errorSmoother.clear();
        PalMoreParticleCompat.onSceneClosed(level, this);
        marker = 0;
        remoteParticleIndex = 0;
        if (compensator != null) {
            compensator.resetForBranch(nextDef.length(), frame.seconds());
        }
        before = null;
        current = null;
        accept(frame);
    }

    void promoteFromPrediction(SceneDefinition authDef, ScenePacket.Start authStart,
                               ScenePacket.Frame authFrame, UUID authSessionId) {
        double sampleTime = currentSampleSeconds(0.0F);
        Map<Integer, BoneTrack.Pose> predictedPoses = new HashMap<>();
        for (Role role : roles.values()) {
            predictedPoses.put(role.index, sampleRolePose(role, 0.0F));
        }
        this.sessionId = authSessionId;
        this.definition = authDef;
        this.remote = authStart;
        this.blendConfig = authStart.blend() != null && authStart.blend().active() ? authStart.blend() : authDef.blend();
        this.staleTimeoutTicks = authStart.clientStaleTimeoutTicks();
        this.compensator = new ClientTimelineCompensator(authDef.length(), authStart.latencyCompensationScale(),
                ClientTimelineCompensator.DEFAULT_MAX_EXTRAPOLATION, true);
        this.postReleaseBlendOut = false;

        roles.clear();
        var participants = authDef.participants();
        for (int index = 0; index < participants.size(); index++) {
            var participant = participants.get(index);
            var binding = authStart.roles().get(index);
            Object visual = binding.item() == null ? binding.block() : binding.item();
            roles.put(participant.role(), new Role(index, participant, visual, binding.entityId(),
                    binding.driven(), binding.bones()));
        }
        history.reset();
        errorSmoother.clear();
        PalMoreParticleCompat.onSceneClosed(level, this);
        remoteParticleIndex = 0;
        before = null;
        current = null;
        accept(authFrame);
        for (Role role : roles.values()) {
            BoneTrack.Pose prev = predictedPoses.get(role.index);
            if (prev != null && role.index < authFrame.poses().size()) {
                errorSmoother.recordDiscontinuity(role.index, prev, authFrame.poses().get(role.index));
            }
        }
    }

    void acceptRoleMutation(ScenePacket.RoleMutation mutation) {
        if (mutation == null) return;
        Role existing = roles.get(mutation.roleName());
        if (existing == null) return;
        var b = mutation.replacement();
        Object visual = b.item() == null ? b.block() : b.item();
        roles.put(mutation.roleName(), new Role(existing.index, existing.participant, visual,
                b.entityId(), b.driven(), b.bones()));
    }

    void acceptPropMutation(ScenePacket.PropMutation mutation) {
        if (mutation == null) return;
        double now = currentSampleSeconds(0.0F);
        switch (mutation.op()) {
            case SPAWN -> propManager.spawn(new SceneProp.Spec(
                    mutation.propId(), mutation.item(), mutation.block(),
                    mutation.attachRole(), mutation.attachSocket(),
                    mutation.offsetPx(), mutation.rotationDeg(), mutation.scale()));
            case TRANSFER -> propManager.transfer(
                    new SceneProp.Transfer(mutation.propId(), mutation.attachRole(),
                            mutation.attachSocket(), mutation.blendSeconds()),
                    now, this::resolveClientSocket);
            case RELEASE -> propManager.release(mutation.propId());
        }
    }

    boolean involvesEntity(int entityId) {
        if (subjectId() == entityId) return true;
        for (Role role : roles.values()) {
            Entity e = role.entity();
            if (e != null && e.getId() == entityId && !isRoleDetached(role)) return true;
        }
        return false;
    }

    private SceneSocket.Transform resolveClientSocket(String roleName, String socketId) {
        Role target = roles.get(roleName);
        if (target == null || isRoleDetached(target)) return null;
        Entity entity = target.entity();
        if (entity == null) return null;
        return ClientSocketResolver.resolve(entity, socketId, definition.sockets(), 0.0F);
    }

    void acceptStop(ScenePacket.Stop stop) {
        if (closed()) return;
        closeControls();
        if (stop != null && stop.allowBlendOut() && stop.blendOutSeconds() > 1e-4 && current != null) {
            beginPostReleaseBlendOut(stop.blendOutSeconds(), stop.curve());
            return;
        }
        finish(State.CANCELLED);
    }

    private void beginPostReleaseBlendOut(double durationSeconds, SceneBlend.Curve curve) {
        if (postReleaseBlendOut) return;
        closeControls();
        if (primaryStarted && activePrimaryStop != null) {
            activePrimaryStop.run();
            primaryStarted = false;
        }
        postReleaseBlendOut = true;
        prevPostReleaseElapsed = 0.0;
        postReleaseElapsed = 0.0;
        postReleaseDuration = Math.max(0.02, durationSeconds);
        postReleaseCurve = curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve;
    }

    private void captureOutgoingSnapshots(double atSeconds) {
        outgoingRoleSnapshots.clear();
        for (Role role : roles.values()) {
            BoneTrack.Pose rootPose = sampleRolePose(role, 0.0F);
            outgoingRoleSnapshots.put(role.participant.role(), PoseSnapshot.capture(rootPose, role.bones, atSeconds));
        }
    }

    private void present(ScenePacket.Frame frame) {
        before = current == null ? frame : current;
        current = frame;
        state = frame.approaching() ? State.APPROACHING : State.PLAYING;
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
                LOGGER.error("Client time scale provider failed for {}", definition.id(), error);
            }
        }
        return Math.max(0.0, Math.min(TickRateClock.MAX_TIME_SCALE, scale));
    }

    private double activePlaybackRate() {
        if (remote != null) {
            if (compensator != null) return compensator.playbackRate();
            return current != null ? current.playbackRate() : 1.0;
        }
        if (localClock != null) return localClock.effectivePlaybackRate();
        return localPlaybackRate;
    }

    void tick(Entity player) {
        if (closed()) return;
        if (postReleaseBlendOut) {
            double rate = activePlaybackRate();
            double blendOutRate = rate > 1.0e-4 ? rate : 1.0;
            prevPostReleaseElapsed = postReleaseElapsed;
            postReleaseElapsed += 0.05 * blendOutRate;
            if (postReleaseElapsed >= postReleaseDuration) {
                finish(State.FINISHED);
            }
            return;
        }

        if (remote != null) {
            double remoteRate = Math.max(0.0, activePlaybackRate());
            prevCrossfadeElapsed = crossfadeElapsed;
            if (crossfadeDuration > 1e-6 && crossfadeElapsed < crossfadeDuration) {
                crossfadeElapsed = Math.min(crossfadeDuration, crossfadeElapsed + 0.05 * remoteRate);
            }
            if (compensator != null) {
                compensator.advanceTick(0.05);
                errorSmoother.decay(0.05);
                if (compensator.isStale(staleTimeoutTicks)) {
                    LOGGER.warn("Remote interactive scene {} timed out after {} ticks without frames; releasing controls",
                            definition.id(), compensator.ticksSinceLastPacket());
                    finish(State.CANCELLED);
                    return;
                }
            }
            syncDrivenEntities(player);
            if (current != null && !current.approaching()) {
                double remoteTime = current.seconds();
                while (marker < definition.markers().size() && definition.markers().get(marker).seconds() <= remoteTime) {
                    var value = definition.markers().get(marker++);
                    executeTimelineMolang(value.instruction(), remoteTime);
                }
                dispatchRemotePalMoreParticles(remoteTime);
            }
            return;
        }

        if (finalFrame) {
            if (tryLocalEndBranch()) return;
            if (blendConfig.outMode() == SceneBlend.OutMode.POST_RELEASE && blendConfig.out().active()) {
                beginPostReleaseBlendOut(blendConfig.out().seconds(), blendConfig.out().curve());
                return;
            }
            finish(State.FINISHED);
            return;
        }
        if (!subject.valid().getAsBoolean() || roles.values().stream().anyMatch(role -> !role.detached && !role.valid())) {
            finish(State.CANCELLED);
            return;
        }

        float tickRate = TickRateCompat.tickRate(level);
        boolean frozen = TickRateCompat.isFrozen(level);
        boolean stepping = TickRateCompat.isSteppingForward(level);
        double activeLocalScale = resolveLocalTimeScale();
        int ticks = branchDepth == 0 ? subject.transitionTicks() : 0;
        boolean approaching;
        double blend;
        double time;
        if (localTransitionTicks < ticks) {
            approaching = true;
            blend = ticks == 0 ? 1.0 : Math.min(1.0, localTransitionTicks / ticks);
            localClock.previewEffectiveRate(tickRate, frozen, stepping, activeLocalScale);
            if ((!frozen || stepping || options.advanced().clockMode() == TickRateClock.Mode.GAME_TICK)
                    && activeLocalScale > 0.0) {
                localTransitionTicks += activeLocalScale;
            }
            time = startOffsetSeconds;
        } else {
            approaching = false;
            blend = 1.0;
            if (!localResetFramePending) {
                localClock.advance(tickRate, frozen, stepping, System.nanoTime(), activeLocalScale);
            } else {
                localResetFramePending = false;
                localClock.reset(startOffsetSeconds, System.nanoTime());
                localClock.previewEffectiveRate(tickRate, frozen, stepping, activeLocalScale);
            }
            time = Math.min(definition.length(), localClock.elapsedSeconds());
        }
        prevCrossfadeElapsed = crossfadeElapsed;
        if (crossfadeDuration > 1e-6 && crossfadeElapsed < crossfadeDuration) {
            crossfadeElapsed = Math.min(crossfadeDuration, crossfadeElapsed + 0.05 * Math.max(0.0, localClock.effectivePlaybackRate()));
        }
        var poses = new ArrayList<BoneTrack.Pose>(roles.size());
        var rolePositions = new LinkedHashMap<String, Vec3>(roles.size());
        long detachedMask = 0L;

        for (var role : roles.values()) {
            if (role.detached) {
                detachedMask |= (1L << role.index);
                BoneTrack.Pose fallback = role.bound != null ? role.actual(role.bound) : role.initial;
                poses.add(fallback);
                rolePositions.put(role.participant.role(), fallback.position());
                continue;
            }
            var target = role.sampleLocal(time);
            if (role.bound == null || role.participant.root() == null) {
                if (role.bound != null) target = role.actual(role.bound);
                poses.add(target);
                rolePositions.put(role.participant.role(), target.position());
                continue;
            }
            Vec3 firstFrame = target.position();
            if (approaching) target = role.initial.lerp(target, blend);
            if (!role.hasStartWarp() && options.checkApproachPath() && !alignment.containsKey(role.participant.role())) {
                Vec3 previous = current == null ? role.initial.position() : current.poses().get(role.index).position();
                if (!SceneCollision.canApproach(role.bound, previous, target.position())) {
                    var result = new AlignmentResult(role.participant.role(), AlignmentResult.Status.BLOCKED,
                            role.initial.position(), firstFrame, previous);
                    alignment.put(result.role(), result);
                    finish(State.CANCELLED);
                    options.alignment().accept(result);
                    return;
                }
            }
            if (!approaching && !alignment.containsKey(role.participant.role())) {
                boolean correct = ticks > 0 || role.hasStartWarp() || options.snapWithoutTransition()
                        || role.initial.position().distanceTo(target.position()) <= options.alignmentTolerance();
                var result = new AlignmentResult(role.participant.role(), correct ? AlignmentResult.Status.ALIGNED
                        : AlignmentResult.Status.MISALIGNED, role.initial.position(), target.position(),
                        correct ? target.position() : role.initial.position());
                alignment.put(result.role(), result);
                if (!correct) finish(State.CANCELLED);
                options.alignment().accept(result);
                if (closed()) return;
            }
            poses.add(target);
            rolePositions.put(role.participant.role(), target.position());
        }
        accept(new ScenePacket.Frame(time, approaching, poses, 0, level.getGameTime(), (short) 0,
                localClock.effectivePlaybackRate(), detachedMask, localEpoch));
        if (!approaching) {
            while (marker < definition.markers().size() && definition.markers().get(marker).seconds() <= time) {
                var value = definition.markers().get(marker++);
                executeTimelineMolang(value.instruction(), time);
                options.marker().accept(new PlaybackOptions.Marker(this, value.instruction(), value.seconds()));
                if (closed()) return;
                if (tryLocalMarkerBranch(value.instruction(), time)) return;
            }
            effects.dispatch(level, this, definition, options, subject.nativePlayback(), time,
                    () -> subject.frame().get().position(), subject.entity(),
                    role -> rolePositions.getOrDefault(role, subject.frame().get().position()),
                    role -> {
                        Role value = roles.get(role);
                        return value == null || value.detached ? null : value.entity();
                    }, this::closed, molangVars);
            if (closed()) return;
            if (tryLocalWindowBranch(time)) return;
        }
        finalFrame = !approaching && time >= definition.length();
    }

    private void executeTimelineMolang(String instruction, double time) {
        if (!MolangExpression.looksLikeTimelineScript(instruction)) return;
        try {
            Entity primary = subjectId() >= 0 ? level.getEntity(subjectId()) : (subject != null ? subject.entity() : null);
            MolangExpression.parse(instruction).evaluate(
                    MolangContext.of(level, primary, null, time, definition.length(), 0.0F, molangVars));
        } catch (RuntimeException ignored) {}
    }

    private void dispatchRemotePalMoreParticles(double remoteTime) {
        if (!PalMoreParticleCompat.available()) return;
        var particles = definition.particles();
        while (remoteParticleIndex < particles.size() && particles.get(remoteParticleIndex).seconds() <= remoteTime) {
            var kf = particles.get(remoteParticleIndex++);
            if (remote != null && remote.nativePrimary() && kf.role() == null) continue;
            Entity source;
            if (kf.role() == null) {
                int subjId = subjectId();
                source = subjId >= 0 ? level.getEntity(subjId) : null;
            } else {
                Role role = roles.get(kf.role());
                source = role == null || isRoleDetached(role) ? null : role.entity();
            }
            if (!PalMoreParticleCompat.handlesPlayer(source)) continue;
            if (SceneEffectRegistry.particle(kf.effect()) != null) continue;
            if (kf.condition() != null) {
                MolangContext mCtx = MolangContext.of(level, source, kf.role(), remoteTime, definition.length(), 0.0F, molangVars);
                if (!kf.condition().evaluateBool(mCtx)) continue;
            }
            PalMoreParticleCompat.dispatchSceneParticle(level, this, source, kf.seconds(),
                    kf.effect(), kf.locator(), kf.script());
        }
    }

    private MolangContext sceneMolangContext(double time, float partialTick) {
        Entity primary = subjectId() >= 0 ? level.getEntity(subjectId()) : (subject != null ? subject.entity() : null);
        return MolangContext.of(level, primary, null, time, definition.length(), partialTick, molangVars);
    }

    private boolean tryLocalMarkerBranch(String instruction, double time) {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), time, instruction, sceneMolangContext(time, 0.0F));
        var match = BranchEvaluator.selectMarkerBranch(definition.branches(), instruction, ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeLocalBranch(match.resolveTarget(definition.id()), match.id(),
                new SceneBranch.Transition(match.blendSeconds(), SceneBlend.Curve.SMOOTHSTEP, 0.0,
                        match.inheritBindings(), match.inheritWarpTargets(), null, null));
        return true;
    }

    private boolean tryLocalWindowBranch(double time) {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), time, null, sceneMolangContext(time, 0.0F));
        var match = BranchEvaluator.selectWindowBranch(definition.branches(), time, ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeLocalBranch(match.resolveTarget(definition.id()), match.id(),
                new SceneBranch.Transition(match.blendSeconds(), SceneBlend.Curve.SMOOTHSTEP, 0.0,
                        match.inheritBindings(), match.inheritWarpTargets(), null, null));
        return true;
    }

    private boolean tryLocalEndBranch() {
        if (definition.branches().isEmpty() || branchDepth >= BranchEvaluator.MAX_BRANCH_DEPTH) return false;
        var ctx = new SceneBranch.Context(this, definition.id(), seconds(), null, sceneMolangContext(seconds(), 0.0F));
        var match = BranchEvaluator.selectEndBranch(definition.branches(), ctx, options.advanced().branchConditions());
        if (match == null) return false;
        executeLocalBranch(match.resolveTarget(definition.id()), match.id(),
                new SceneBranch.Transition(match.blendSeconds(), SceneBlend.Curve.SMOOTHSTEP, 0.0,
                        match.inheritBindings(), match.inheritWarpTargets(), null, null));
        return true;
    }

    private void executeLocalBranch(SceneId targetId, String branchId, SceneBranch.Transition transition) {
        if (remote != null || closed()) throw new IllegalStateException("Cannot branch an inactive or remote scene locally");
        SceneDefinition nextDef = ClientScenes.definition(targetId);
        if (nextDef == null) throw new IllegalArgumentException("Unknown client branch target " + targetId);
        SceneId prevId = definition.id();
        captureOutgoingSnapshots(seconds());
        PalMoreParticleCompat.onSceneClosed(level, this);
        branchDepth++;
        localEpoch++;

        if (transition.playNextPrimary() != null) {
            if (activePrimaryStop != null) activePrimaryStop.run();
            transition.playNextPrimary().run();
            activePrimaryStop = transition.stopNextPrimary() != null ? transition.stopNextPrimary() : () -> {};
        } else if (options.advanced().branchSubjectSwitcher() != null) {
            if (activePrimaryStop != null) activePrimaryStop.run();
            Runnable stopNext = options.advanced().branchSubjectSwitcher().onBranch(targetId, transition);
            activePrimaryStop = stopNext != null ? stopNext : () -> {};
        }

        var oldBindings = new LinkedHashMap<String, Object>();
        if (transition.inheritBindings()) {
            roles.forEach((k, v) -> oldBindings.put(k, v.entity() != null ? v.entity() : v.visual));
        }
        this.definition = nextDef;
        this.blendConfig = options.advanced().blendOverride() != null ? options.advanced().blendOverride() : nextDef.blend();
        this.crossfadeDuration = transition.blendSeconds();
        this.crossfadeCurve = transition.curve();
        this.prevCrossfadeElapsed = 0.0;
        this.crossfadeElapsed = 0.0;
        this.localTransitionTicks = 0.0;
        this.startOffsetSeconds = Math.min(nextDef.length(), transition.startAtSeconds());
        if (this.localClock != null) {
            this.localClock.reset(this.startOffsetSeconds, System.nanoTime());
        }
        this.localResetFramePending = true;
        this.marker = 0;
        this.finalFrame = false;
        this.effects.reset();
        primaryBones.clear();
        if (!subject.nativePlayback()) readBones(nextDef.primaryAnimation().getAsJsonObject("bones"), Map.of(), primaryBones, "primary");
        roles.clear();
        int idx = 0;
        for (var p : nextDef.participants()) {
            Object val = oldBindings.get(p.role());
            roles.put(p.role(), new Role(idx++, p, val, -1, false,
                    initialBindings.boneMappings().getOrDefault(p.role(), Map.of())));
        }
        before = null;
        current = null;
        options.advanced().branchHandler().accept(new SceneBranch.Event(this, prevId, targetId, branchId, transition.blendSeconds()));
        tick(null);
    }

    void syncInitialEntities(Entity player) {
        if (remote != null && !closed()) {
            syncDrivenEntities(player);
        }
    }

    /**
     * Synchronizes all physically driven role entities (both local player and non-player participants)
     * across the exact render tick interval {@code [partialTick=0.0, partialTick=1.0]} by maintaining
     * {@code xo/yo/zo -> setPos(curr)} (and shortest-arc unwrapped body/head yaw for non-player roles).
     * This keeps vanilla {@code Entity.getPosition(partialTick)}, cameras, and {@code ClientActor.pose()}
     * strictly phase-locked at high frame rates without 20 Hz stepping.
     */
    private void syncDrivenEntities(Entity player) {
        if (current == null || postReleaseBlendOut) {
            closeControls();
            return;
        }
        if (player == null || !player.isAlive() || (controlled != null && controlled != player)) {
            closeControls();
        }

        boolean matchedLocalPlayer = false;
        for (Role role : roles.values()) {
            boolean detachedOrVisual = current.isDetached(role.index) || current.isVisualOnly(role.index);
            boolean isLocalPlayer = player != null && role.entityId == player.getId();
            if (isLocalPlayer) {
                matchedLocalPlayer = true;
                if (detachedOrVisual || !player.isAlive()) {
                    closeControls();
                    continue;
                }
            } else if (detachedOrVisual) {
                continue;
            }

            if (role.physical) {
                Entity entity = isLocalPlayer ? player : role.entity();
                if (entity != null && entity.isAlive()) {
                    BoneTrack.Pose prevPose = sampleRolePose(role, 0.0F);
                    BoneTrack.Pose currPose = sampleRolePose(role, 1.0F);
                    entity.xo = prevPose.position().x;
                    entity.yo = prevPose.position().y;
                    entity.zo = prevPose.position().z;
                    entity.setPos(currPose.position());
                    if (!isLocalPlayer || remote.moveLock()) {
                        entity.setDeltaMovement(Vec3.ZERO);
                    }
                    if (!isLocalPlayer) {
                        float currYaw = (float) currPose.rotation().y;
                        // Unwrap prevYaw relative to currYaw so vanilla's linear Mth.lerp(pt, yRotO, yRot)
                        // always follows the shortest arc across the +-180 deg seam.
                        float deltaYaw = (float) (((currPose.rotation().y - prevPose.rotation().y + 180.0) % 360.0 + 360.0) % 360.0 - 180.0);
                        float unwrappedPrevYaw = currYaw - deltaYaw;
                        entity.yRotO = unwrappedPrevYaw;
                        entity.setYRot(currYaw);
                        if (entity instanceof LivingEntity living) {
                            living.yBodyRotO = unwrappedPrevYaw;
                            living.yBodyRot = currYaw;
                            living.yHeadRotO = unwrappedPrevYaw;
                            living.yHeadRot = currYaw;
                        }
                    }
                }
            }

            if (isLocalPlayer && player.isAlive() && controlled != player
                    && (role.physical && remote.moveLock() || remote.attackLock() || remote.interactionLock())) {
                closeControls();
                controlled = player;
                control = AnimationControls.acquire(player, new AnimationControls.Options(false,
                        role.physical && remote.moveLock(), remote.attackLock(), remote.interactionLock()));
            }
        }
        if (!matchedLocalPlayer) {
            closeControls();
        }
    }

    void collectSubscribedEntities(Map<Integer, Set<String>> entityBones) {
        if (closed()) return;
        for (TargetAnchor.Spec spec : definition.anchors().values()) {
            if (spec.role() == null || spec.bone() == null) continue;
            Role role = roles.get(spec.role());
            if (role == null) continue;
            Entity entity = role.entity();
            if (entity != null) {
                entityBones.computeIfAbsent(entity.getId(), ignored -> new java.util.HashSet<>()).add(spec.bone());
            }
        }
        for (Role role : roles.values()) {
            if (!role.ikConstraints.isEmpty()) {
                Entity entity = role.entity();
                if (entity != null) {
                    var set = entityBones.computeIfAbsent(entity.getId(), ignored -> new java.util.HashSet<>());
                    for (IkConstraint.Spec ik : role.ikConstraints) set.addAll(ik.chain());
                }
            }
        }
        for (SceneSocket.Spec sock : definition.sockets().values()) {
            Role role = roles.get(sock.role());
            Entity entity = role == null || isRoleDetached(role) ? null : role.entity();
            if (entity != null && sock.bone() != null && !sock.bone().isBlank()) {
                entityBones.computeIfAbsent(entity.getId(), ignored -> new java.util.HashSet<>()).add(sock.bone());
            }
        }
    }

    ClientActor actor(Entity entity, float partialTick) {
        if (closed() || current == null) return null;
        Role preview = null;
        for (Role role : roles.values()) {
            if (isRoleDetached(role)) continue;
            var bound = role.entity();
            if (bound == entity) return role.actor(partialTick);
            if (preview == null && bound == null
                    && (role.visual == entity || (isRoleVisualOnly(role) && role.cachedEntity == entity))) {
                preview = role;
            }
        }
        int subjectId = subjectId();
        if (!primaryBones.isEmpty() && subjectId >= 0 && entity.getId() == subjectId) {
            double t = currentSampleSeconds(partialTick);
            var pose = new BoneTrack.Pose(entity.getPosition(partialTick), new Vec3(0, entity.getViewYRot(partialTick), 0), BoneTrack.UNIT_SCALE);
            var weights = evaluateBlendWeights("primary", t, partialTick);
            return new ClientActor("primary", entity, entity, false, pose, t, primaryBones, primaryMissing, weights, Map.of());
        }
        return preview == null ? null : preview.actor(partialTick);
    }

    Entity subjectFor(Entity participant, String roleName) {
        if (closed() || current == null) return null;
        Role role = roles.get(roleName);
        if (role == null || isRoleDetached(role) || role.entity() != participant) return null;
        int id = subjectId();
        return id < 0 ? null : level.getEntity(id);
    }

    private int subjectId() {
        if (remote != null) return remote.subjectId();
        return subject.entity() == null ? -1 : subject.entity().getId();
    }

    void collectExtras(List<ClientActor> result, float partialTick, java.util.function.Predicate<Entity> submitted) {
        if (closed() || current == null) return;
        for (var role : roles.values()) {
            if (isRoleDetached(role)) continue;
            Entity entity = role.entity();
            if (entity != null) {
                if (!submitted.test(entity)) {
                    result.add(role.actor(partialTick));
                }
            } else if (role.entityId < 0 || (isRoleVisualOnly(role) && role.cachedEntity != null)) {
                result.add(role.actor(partialTick));
            }
        }
        if (!propManager.isEmpty()) {
            double t = currentSampleSeconds(partialTick);
            for (ScenePropManager.ActiveProp prop : propManager.all()) {
                Object visual = prop.spec().item() != null ? prop.spec().item() : prop.spec().block();
                if (visual == null) continue;
                SceneSocket.Transform tr = prop.evaluateWorldTransform(t, this::resolveClientSocket);
                if (tr == null) continue;
                org.joml.Vector3f eulerRad = tr.orientation().getEulerAnglesYXZ(new org.joml.Vector3f());
                Vec3 rotDeg = new Vec3(Math.toDegrees(eulerRad.x), Math.toDegrees(eulerRad.y), Math.toDegrees(eulerRad.z));
                var pose = new BoneTrack.Pose(tr.position(), rotDeg, prop.spec().scale());
                result.add(new ClientActor("prop:" + prop.id(), visual, null, false, pose, t,
                        Map.of(), ClientActor.diagnostics(), BlendEvaluator.Weights.FULL, Map.of()));
            }
        }
    }

    CameraPose camera(Entity player, float partialTick) {
        if (player == null || !player.isAlive() || closed() || current == null) return null;
        if (!layer().mask().controlsCamera()) return null;
        var mode = remote == null ? options.camera() : remote.camera();
        if (mode == PlaybackOptions.CameraMode.VANILLA) return null;
        var actor = actor(player, partialTick);
        int subjectId = subjectId();
        if ((actor == null || !roles.containsKey(actor.role())) && subjectId >= 0 && player.getId() == subjectId
                && (mode == PlaybackOptions.CameraMode.LOCKED || mode == PlaybackOptions.CameraMode.AUTO && definition.camera() != null)) {
            double t = currentSampleSeconds(partialTick);
            var pose = new BoneTrack.Pose(player.getPosition(partialTick), new Vec3(0, player.getViewYRot(partialTick), 0), BoneTrack.UNIT_SCALE);
            var weights = evaluateBlendWeights("primary", t, partialTick);
            actor = new ClientActor("primary", player, player, false, pose, t, primaryBones, primaryMissing, weights, Map.of());
        }
        if (actor == null) return null;
        float camWeight = actor.blend().camera();
        if (camWeight <= 1e-4F) return null;

        if (mode == PlaybackOptions.CameraMode.AUTO || mode == PlaybackOptions.CameraMode.FOLLOW) {
            var role = roles.get(actor.role());
            if ((role == null || role.participant.root() == null)
                    && (mode != PlaybackOptions.CameraMode.AUTO || definition.camera() == null)) return null;
        }
        if (cameraBasisYaw == null) cameraBasisYaw = (double) player.getYRot();
        if ((mode == PlaybackOptions.CameraMode.AUTO || mode == PlaybackOptions.CameraMode.LOCKED) && definition.camera() != null) {
            var authored = definition.camera().sample(actor.seconds(), actor.molangContext());
            var anchor = new SceneSubject.Frame(actor.pose().position(), (float) actor.pose().rotation().y);
            var position = anchor.position().add(anchor.offset(authored.position().scale(1.0 / 16.0)));
            var rotated = authored.rotation().add(0, anchor.yaw(), 0);
            return new CameraPose(PlaybackOptions.CameraMode.LOCKED,
                    new BoneTrack.Pose(position, rotated, authored.scale()), actor.physical(), 0, true, camWeight);
        }
        return new CameraPose(mode, actor.pose(), actor.physical(), cameraBasisYaw, false, camWeight);
    }

    private BlendEvaluator.Weights evaluateBlendWeights(String roleName, double sampleSeconds, float partialTick) {
        double alpha = Math.max(0.0, Math.min(1.0, partialTick));
        double prElapsed = postReleaseBlendOut
                ? prevPostReleaseElapsed + (postReleaseElapsed - prevPostReleaseElapsed) * alpha : 0.0;
        double cfElapsed = crossfadeDuration > 1e-6
                ? prevCrossfadeElapsed + (crossfadeElapsed - prevCrossfadeElapsed) * alpha : 0.0;
        return BlendEvaluator.evaluate(blendConfig, sampleSeconds, definition.length(),
                postReleaseBlendOut, prElapsed, postReleaseDuration, postReleaseCurve,
                outgoingRoleSnapshots.get(roleName), cfElapsed, crossfadeDuration, crossfadeCurve);
    }

    private double currentSampleSeconds(float partialTick) {
        if (current == null) return 0.0;
        if (postReleaseBlendOut) return current.seconds();
        if (remote != null && compensator != null) {
            return compensator.sampleSeconds(partialTick);
        }
        return before.seconds() + (current.seconds() - before.seconds()) * partialTick;
    }

    private BoneTrack.Pose sampleRolePose(Role role, float partialTick) {
        if (remote != null && compensator != null && !history.isEmpty()) {
            double t = currentSampleSeconds(partialTick);
            BoneTrack.Pose base = history.sampleRole(role.index, t, compensator.maxExtrapolationSeconds());
            return errorSmoother.apply(role.index, base);
        }
        var a = before.poses().get(role.index);
        var b = current.poses().get(role.index);
        return a.lerp(b, partialTick);
    }

    private boolean isRoleDetached(Role role) {
        return role.detached || (current != null && current.isDetached(role.index));
    }

    private boolean isRoleVisualOnly(Role role) {
        return role.visualOnly || (current != null && current.isVisualOnly(role.index));
    }

    private TargetAnchor.Transform resolveClientAnchor(Role requester, String anchorId, double atSeconds) {
        TargetAnchor.Provider provider = dynamicAnchors.get(anchorId);
        TargetAnchor.Spec spec = definition.anchors().get(anchorId);
        Entity targetEntity = null;
        if (spec != null && spec.role() != null) {
            Role targetRole = roles.get(spec.role());
            if (targetRole != null && !isRoleDetached(targetRole)) targetEntity = targetRole.entity();
        }
        TargetAnchor.Transform resolved = ClientAnchorResolver.resolve(
                targetEntity, requester.entity(), spec, provider, requester.participant.role(), atSeconds, definition.sockets());
        if (resolved != null) return resolved;
        Role direct = roles.get(anchorId);
        if (direct != null && !isRoleDetached(direct) && direct.entity() != null) {
            return TargetAnchor.Transform.explicit(direct.entity().position(), direct.entity().getYRot());
        }
        return null;
    }

    private void readBones(com.google.gson.JsonObject source, Map<String, String> mapping,
                           Map<String, BoneTrack> destination, String role) {
        if (source == null) return;
        source.entrySet().forEach(entry -> {
            String name = mapping.getOrDefault(entry.getKey(), entry.getKey());
            try {
                if (destination.putIfAbsent(name, BoneTrack.read(entry.getValue().getAsJsonObject())) != null) {
                    LOGGER.warn("Scene {} role {} maps multiple tracks to {}", definition.id(), role, name);
                }
            } catch (IllegalArgumentException error) {
                LOGGER.warn("Scene {} role {} could not sample bone {}: {}", definition.id(), role, name, error.getMessage());
            }
        });
    }

    private double seconds() {
        return current == null ? 0 : current.seconds();
    }

    private void closeControls() {
        if (control != null) control.close();
        controlled = null;
        control = null;
    }

    private void finish(State finalState) {
        if (closed()) return;
        state = finalState;
        postReleaseBlendOut = false;
        PalMoreParticleCompat.onSceneClosed(level, this);
        closeControls();
        for (Role role : roles.values()) {
            role.cachedEntity = null;
        }
        if (primaryStarted && activePrimaryStop != null) {
            activePrimaryStop.run();
            primaryStarted = false;
        }
    }

    boolean closed() {
        return state == State.FINISHED || state == State.CANCELLED;
    }

    @Override public State state() { return state; }
    @Override public SceneId sceneId() { return definition.id(); }
    @Override public UUID sessionId() { return sessionId; }
    @Override public SceneLayer.Config layer() {
        if (remote != null) return remote.layer();
        return options != null ? options.advanced().layer() : SceneLayer.Config.BASE;
    }
    @Override public int epoch() {
        return current != null ? current.epoch() : localEpoch;
    }
    @Override public Set<String> roles() { return Set.copyOf(roles.keySet()); }
    @Override public void setPlaybackRate(double rate) {
        if (remote != null || closed()) {
            throw new IllegalStateException("Only active local scenes support direct playback rate updates");
        }
        this.localPlaybackRate = TickRateClock.validateTimeScale(rate);
        if (this.localClock != null) {
            this.localClock.setLocalTimeScale(resolveLocalTimeScale());
        }
    }
    @Override public double playbackRate() {
        return remote != null ? activePlaybackRate() : localPlaybackRate;
    }
    @Override public void setTimeScaleProvider(ToDoubleFunction<SceneHandle> provider) {
        if (remote != null || closed()) {
            throw new IllegalStateException("Only active local scenes support dynamic time scale providers");
        }
        this.timeScaleProvider = provider;
        if (this.localClock != null) {
            this.localClock.setLocalTimeScale(resolveLocalTimeScale());
        }
    }
    @Override public double effectivePlaybackRate() {
        return activePlaybackRate();
    }
    @Override public void setVariable(String name, double value) { molangVars.set(name, value); }
    @Override public double getVariable(String name) { return molangVars.get(name); }
    @Override public Map<String, AlignmentResult> alignmentResults() { return Map.copyOf(alignment); }

    /** Hot-reload safe migration on client resource pack reload (A19). */
    void migrateOnReload(Map<SceneId, SceneDefinition> updatedDefinitions) {
        if (closed() || updatedDefinitions == null) return;
        SceneDefinition updated = updatedDefinitions.get(definition.id());
        SceneReloadMigrator.Plan plan = SceneReloadMigrator.plan(definition, updated, seconds());
        if (!plan.canMigrateInPlace()) {
            finish(State.CANCELLED);
            return;
        }
        if (plan.compatibility() == SceneReloadMigrator.Compatibility.UNCHANGED) return;
        this.definition = plan.targetDefinition();
        if (remote == null && localClock != null) {
            localClock.reset(plan.migratedSeconds(), System.nanoTime());
        }
        this.marker = plan.migratedMarkerIndex();
        this.effects.seek(this.definition, plan.migratedSeconds());
        this.remoteParticleIndex = 0;
        var migratedParticles = this.definition.particles();
        while (this.remoteParticleIndex < migratedParticles.size()
                && migratedParticles.get(this.remoteParticleIndex).seconds() <= plan.migratedSeconds() + 1e-6) {
            this.remoteParticleIndex++;
        }
        primaryBones.clear();
        boolean nativePrimary = remote != null ? remote.nativePrimary() : subject.nativePlayback();
        if (!nativePrimary) {
            readBones(definition.primaryAnimation().getAsJsonObject("bones"), Map.of(), primaryBones, "primary");
        }
        for (var p : definition.participants()) {
            Role role = roles.get(p.role());
            if (role == null) continue;
            role.bones.clear();
            Map<String, String> mapping = initialBindings != null
                    ? initialBindings.boneMappings().getOrDefault(p.role(), Map.of()) : Map.of();
            p.bones().forEach((authoredName, track) -> {
                String mapped = mapping.getOrDefault(authoredName, authoredName);
                role.bones.putIfAbsent(mapped, track);
            });
        }
    }

    /** Collects per-entity layer samples for multi-scene composition before publishing {@link RenderPoseSnapshot}s (A08/A09/A16). */
    void collectEntitySamples(Map<Integer, List<ClientScenes.EntityLayerEntry>> out) {
        if (closed() || current == null) return;
        for (Role role : roles.values()) {
            if (isRoleDetached(role)) continue;
            Entity entity = role.entity();
            if (entity == null) continue;
            out.computeIfAbsent(entity.getId(), ignored -> new ArrayList<>(2))
                    .add(new ClientScenes.EntityLayerEntry(this, role.actor(0.0F)));
        }
        int subjId = subjectId();
        if (!primaryBones.isEmpty() && subjId >= 0) {
            Entity subjEntity = level.getEntity(subjId);
            if (subjEntity != null) {
                double t = currentSampleSeconds(0.0F);
                var pose = new BoneTrack.Pose(subjEntity.getPosition(0.0F), new Vec3(0, subjEntity.getYRot(), 0), BoneTrack.UNIT_SCALE);
                var weights = evaluateBlendWeights("primary", t, 0.0F);
                var primaryActor = new ClientActor("primary", subjEntity, subjEntity, false, pose, t,
                        primaryBones, primaryMissing, weights, Map.of());
                out.computeIfAbsent(subjId, ignored -> new ArrayList<>(2))
                        .add(new ClientScenes.EntityLayerEntry(this, primaryActor));
            }
        }
    }

    @Override
    public Object binding(String role) {
        Role value = roles.get(role);
        if (value == null) return null;
        Entity entity = value.entity();
        return entity != null ? entity : value.visual;
    }

    @Override public void cancel() { finish(State.CANCELLED); }

    @Override
    public void useWorldCoordinates(String role) {
        Role value = localRole(role);
        var frame = value.motion.reference();
        value.motion.switchReference(() -> frame, value.participant.root(), seconds());
        value.carrier = null;
    }

    @Override
    public void follow(String role, Entity carrier) {
        Role value = localRole(role);
        if (carrier == value.bound || !carrier.isAlive() || carrier.level() != level) {
            throw new IllegalArgumentException("Invalid carrier");
        }
        value.motion.switchReference(() -> SceneSubject.Frame.of(carrier), value.participant.root(), seconds());
        value.carrier = carrier;
    }

    @Override
    public void setWarpTarget(String anchorId, MotionWarp.Target target) {
        if (remote != null || closed()) throw new IllegalStateException("Only active local scenes support direct warp updates");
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
        if (closed()) throw new IllegalStateException("Scene has ended");
        dynamicAnchors.put(Objects.requireNonNull(anchorId), Objects.requireNonNull(provider));
    }

    @Override
    public void branchTo(SceneId target, SceneBranch.Transition transition) {
        executeLocalBranch(Objects.requireNonNull(target), "imperative",
                transition == null ? SceneBranch.Transition.IMMEDIATE : transition);
    }

    @Override
    public void detachRole(String role) {
        localRole(role).detached = true;
    }

    private Role localRole(String name) {
        if (remote != null || closed()) throw new IllegalStateException("Only an active local scene can change reference here");
        Role role = roles.get(name);
        if (role == null) throw new IllegalArgumentException("Unknown role " + name);
        return role;
    }

    public record CameraPose(PlaybackOptions.CameraMode mode, BoneTrack.Pose pose, boolean physical,
                             double baseYaw, boolean authored, float blendWeight) {
        public CameraPose(PlaybackOptions.CameraMode mode, BoneTrack.Pose pose, boolean physical,
                          double baseYaw, boolean authored) {
            this(mode, pose, physical, baseYaw, authored, 1.0F);
        }
    }

    private final class Role {
        final SceneDefinition.Participant participant;
        final int index;
        final Object visual;
        final Entity bound;
        final int entityId;
        final boolean physical;
        final RoleMotion motion;
        final BoneTrack.Pose initial;
        final MotionWarpSolver warpSolver;
        final List<IkConstraint.Spec> ikConstraints;
        final Map<String, BoneTrack> bones = new LinkedHashMap<>();
        final Set<String> missing = ClientActor.diagnostics();
        Entity carrier;
        Entity cachedEntity;
        boolean detached;
        boolean visualOnly;

        Role(int index, SceneDefinition.Participant participant, Object value, int entityId, boolean physical,
             Map<String, String> mapping) {
            this.index = index;
            this.participant = participant;
            this.entityId = entityId;
            this.physical = physical;
            bound = value instanceof Entity entity ? entity : null;
            cachedEntity = bound != null ? bound : (entityId >= 0 ? level.getEntity(entityId) : null);
            visual = value == null && entityId < 0 ? ClientAssets.preview(level, participant) : value;
            carrier = options == null ? null : options.carrier();
            motion = subject == null ? null : new RoleMotion(carrier == null ? subject.frame()
                    : () -> SceneSubject.Frame.of(carrier));
            initial = bound == null ? BoneTrack.IDENTITY : actual(bound);
            participant.bones().forEach((authoredName, track) -> {
                String name = mapping.getOrDefault(authoredName, authoredName);
                if (bones.putIfAbsent(name, track) != null) {
                    LOGGER.warn("Scene {} role {} maps multiple tracks to {}", definition.id(), participant.role(), name);
                }
            });
            var warpList = new ArrayList<MotionWarp.Window>(participant.motionWarping());
            if (options != null) {
                var extraWarp = options.advanced().roleWarpWindows().get(participant.role());
                if (extraWarp != null) warpList.addAll(extraWarp);
            }
            this.warpSolver = (subject != null && !warpList.isEmpty())
                    ? new MotionWarpSolver(warpList, initial, t -> motion.sample(participant.root(), t))
                    : null;

            var ikList = new ArrayList<IkConstraint.Spec>(participant.ikConstraints());
            if (options != null) {
                var extraIk = options.advanced().roleIkConstraints().get(participant.role());
                if (extraIk != null) ikList.addAll(extraIk);
            }
            this.ikConstraints = List.copyOf(ikList);
        }

        Entity entity() {
            if (entityId < 0) return bound;
            Entity live = level.getEntity(entityId);
            if (live != null) cachedEntity = live;
            return live;
        }

        boolean valid() {
            return (bound == null || bound.isAlive() && !bound.isRemoved() && bound.level() == level)
                    && (carrier == null || carrier.isAlive() && !carrier.isRemoved() && carrier.level() == level);
        }

        boolean hasStartWarp() {
            return warpSolver != null && warpSolver.hasWindows();
        }

        BoneTrack.Pose sampleLocal(double time) {
            MolangContext mCtx = MolangContext.of(level, entity(), participant.role(), time, definition.length(), 0.0F, molangVars);
            if (warpSolver != null && warpSolver.hasWindows()) {
                return warpSolver.solve(time, t -> motion.sample(participant.root(), t, mCtx.withTime(t)), anchorId -> {
                    TargetAnchor.Transform resolved = resolveClientAnchor(this, anchorId, time);
                    return resolved == null ? null : MotionWarp.Target.fromAnchor(resolved);
                });
            }
            return motion.sample(participant.root(), time, mCtx);
        }

        BoneTrack.Pose actual(Entity entity) {
            return new BoneTrack.Pose(entity.position(), new Vec3(0, entity.getYRot(), 0), BoneTrack.UNIT_SCALE);
        }

        ClientActor actor(float partialTick) {
            Entity entity = entity();
            boolean holdVisual = isRoleVisualOnly(this);
            Entity renderEntity = entity != null ? entity : (holdVisual ? cachedEntity : null);
            double time = currentSampleSeconds(partialTick);
            MolangContext mCtx = MolangContext.of(level, renderEntity, participant.role(), time, definition.length(), partialTick, molangVars);
            BoneTrack.Pose rootPose = sampleRolePose(this, partialTick);
            BlendEvaluator.Weights weights = evaluateBlendWeights(participant.role(), time, partialTick);
            if (weights.isCrossfading()) {
                rootPose = BlendEvaluator.crossfadePose(weights.outgoing().root(), rootPose, weights.crossfadeProgress());
            }
            if (weights.root() < 0.9999F && entity != null && !holdVisual) {
                BoneTrack.Pose live = new BoneTrack.Pose(entity.getPosition(partialTick),
                        new Vec3(0.0, entity.getViewYRot(partialTick), 0.0), BoneTrack.UNIT_SCALE);
                rootPose = BlendEvaluator.crossfadePose(live, rootPose, weights.root());
            }

            Map<String, SolvedBoneOverride> solvedIk = Map.of();
            if (!ikConstraints.isEmpty() && weights.bones() > 1e-4F) {
                boolean hasBend = PlayerPoseOwnership.hasBendSupport(renderEntity);
                solvedIk = ClientIkEvaluator.evaluate(renderEntity, rootPose, ikConstraints,
                        anchorId -> resolveClientAnchor(this, anchorId, time), time, hasBend, mCtx);
            }

            return new ClientActor(participant.role(), renderEntity == null ? visual : renderEntity, entity, physical && !holdVisual,
                    rootPose, time, bones, missing, weights, solvedIk, mCtx, holdVisual);
        }
    }
}
