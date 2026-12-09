package com.kltyton.interactiveanimation.client.playback;

import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneDiagnostics;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.camera.SceneCamera;
import com.kltyton.interactiveanimation.client.input.SceneInputReporter;
import com.kltyton.interactiveanimation.client.network.ClientPredictionManager;
import com.kltyton.interactiveanimation.client.render.RenderPoseSnapshot;
import com.kltyton.interactiveanimation.client.render.RenderSnapshotStore;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.layer.PoseLayerCompositor;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class ClientScenes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, ClientScene> ACTIVE = new ConcurrentHashMap<>();
    private static final ClientPredictionManager PREDICTIONS = new ClientPredictionManager();
    private static volatile Map<SceneId, SceneDefinition> definitions = Map.of();
    private static ClientLevel world;

    private ClientScenes() {}

    /** Reloads client animation assets and safely migrates any active scenes in place (A19/C06). */
    public static void reload(ResourceManager resources) {
        Map<SceneId, SceneDefinition> reloaded = SceneAssets.client(resources);
        definitions = reloaded;
        for (ClientScene scene : List.copyOf(ACTIVE.values())) {
            scene.migrateOnReload(reloaded);
        }
        ACTIVE.values().removeIf(ClientScene::closed);
    }

    static SceneDefinition definition(SceneId id) {
        return definitions.get(id);
    }

    public static SceneHandle playLocal(SceneSubject subject, SceneId scene, Object... participants) {
        return playLocal(subject, scene, Bindings.ordered(participants), PlaybackOptions.DEFAULT);
    }

    public static SceneHandle playLocal(SceneSubject subject, SceneId scene, Bindings bindings, PlaybackOptions options) {
        var client = Minecraft.getInstance();
        if (!client.isSameThread() || client.level != subject.level()) {
            throw new IllegalStateException("Start a local scene on its client game thread");
        }
        if (!subject.valid().getAsBoolean()) throw new IllegalArgumentException("Inactive primary animation subject");
        updateWorld(client);
        var definition = definitions.get(scene);
        if (definition == null) throw new IllegalArgumentException("Unknown client scene " + scene);
        UUID localId = UUID.randomUUID();
        var playback = new ClientScene(client.level, definition, subject, bindings, options, localId);
        ACTIVE.put(localId, playback);
        playback.start();
        refreshBoneSubscriptions();
        return playback;
    }

    /**
     * Starts a zero-latency client-side predicted scene awaiting authoritative server confirmation.
     * Pass the returned {@link SceneHandle#sessionId()} as {@link PlaybackOptions#prediction(UUID)} on the server.
     */
    public static SceneHandle predictLocal(SceneSubject subject, SceneId scene, Bindings bindings,
                                           PlaybackOptions options, int confirmTimeoutTicks, double rollbackBlendSeconds) {
        var client = Minecraft.getInstance();
        if (!client.isSameThread() || client.level != subject.level()) {
            throw new IllegalStateException("Start a predicted scene on its client game thread");
        }
        if (!subject.valid().getAsBoolean()) throw new IllegalArgumentException("Inactive primary animation subject");
        updateWorld(client);
        var definition = definitions.get(scene);
        if (definition == null) throw new IllegalArgumentException("Unknown client scene " + scene);
        UUID predictionId = options.advanced().predictionId() != null
                ? options.advanced().predictionId() : UUID.randomUUID();
        var playback = new ClientScene(client.level, definition, subject, bindings, options, predictionId);
        ACTIVE.put(predictionId, playback);
        PREDICTIONS.register(predictionId, predictionId, confirmTimeoutTicks, rollbackBlendSeconds);
        playback.start();
        SceneInputReporter.reportPrediction(predictionId, scene, client.level.getGameTime());
        refreshBoneSubscriptions();
        return playback;
    }

    public static SceneHandle predictLocal(SceneSubject subject, SceneId scene, Bindings bindings, PlaybackOptions options) {
        return predictLocal(subject, scene, bindings, options, ClientPredictionManager.DEFAULT_CONFIRM_TIMEOUT_TICKS, 0.15);
    }

    /** Reports a client QTE/input event for the active scene controlling the local player. */
    public static boolean reportInput(String inputKey, SceneClientPacket.InputAction action) {
        var client = Minecraft.getInstance();
        if (client.player == null) return false;
        for (var entry : ACTIVE.entrySet()) {
            if (entry.getValue().involvesEntity(client.player.getId())) {
                return SceneInputReporter.reportInput(entry.getKey(), inputKey, action);
            }
        }
        return false;
    }

    public static void handle(ScenePacket packet) {
        var client = Minecraft.getInstance();
        updateWorld(client);
        if (client.level == null) return;
        try {
            if (packet.rejectedPredictionId() != null) {
                var rejected = PREDICTIONS.reject(packet.rejectedPredictionId());
                if (rejected != null) {
                    rollbackPrediction(rejected);
                }
                refreshBoneSubscriptions();
                return;
            }
            if (packet.roleMutation() != null) {
                var scene = ACTIVE.get(packet.session());
                if (scene != null) scene.acceptRoleMutation(packet.roleMutation());
                refreshBoneSubscriptions();
                return;
            }
            if (packet.propMutation() != null) {
                var scene = ACTIVE.get(packet.session());
                if (scene != null) scene.acceptPropMutation(packet.propMutation());
                return;
            }
            if (packet.frame() == null) {
                var stopped = ACTIVE.get(packet.session());
                if (stopped != null) {
                    stopped.acceptStop(packet.stop());
                    if (stopped.closed()) ACTIVE.remove(packet.session());
                }
            } else if (packet.start() != null) {
                var definition = definitions.get(packet.start().scene());
                if (definition == null) throw new IllegalArgumentException("Missing client scene " + packet.start().scene());
                UUID predId = packet.start().predictionId();
                var confirmed = PREDICTIONS.confirm(predId);
                if (confirmed != null) {
                    ClientScene predicted = ACTIVE.remove(confirmed.localSessionId());
                    if (predicted != null && !predicted.closed()) {
                        predicted.promoteFromPrediction(definition, packet.start(), packet.frame(), packet.session());
                        ACTIVE.put(packet.session(), predicted);
                        refreshBoneSubscriptions();
                        return;
                    }
                }
                var scene = new ClientScene(client.level, definition, packet.start(), packet.frame(), packet.session());
                var previous = ACTIVE.put(packet.session(), scene);
                if (previous != null) previous.cancel();
                scene.syncInitialEntities(client.player);
            } else if (packet.branch() != null) {
                var scene = ACTIVE.get(packet.session());
                if (scene != null) {
                    var nextDef = definitions.get(packet.branch().scene());
                    if (nextDef == null) throw new IllegalArgumentException("Missing client branch scene " + packet.branch().scene());
                    scene.acceptBranch(nextDef, packet.branch(), packet.frame());
                }
            } else {
                var scene = ACTIVE.get(packet.session());
                if (scene != null) scene.accept(packet.frame());
            }
            refreshBoneSubscriptions();
        } catch (RuntimeException error) {
            var failed = ACTIVE.remove(packet.session());
            if (failed != null) failed.cancel();
            refreshBoneSubscriptions();
            LOGGER.error("Scene {} could not be received", packet.session(), error);
        }
    }

    private static void rollbackPrediction(ClientPredictionManager.Entry entry) {
        ClientScene predicted = ACTIVE.get(entry.localSessionId());
        if (predicted == null) return;
        predicted.acceptStop(new ScenePacket.Stop(entry.rollbackBlendSeconds() > 1e-4,
                entry.rollbackBlendSeconds(), ClientPredictionManager.rollbackCurve()));
        if (predicted.closed()) ACTIVE.remove(entry.localSessionId());
    }

    public static void tick(Minecraft client) {
        long t0 = System.nanoTime();
        updateWorld(client);
        SceneInputReporter.tick();
        SceneCamera.tickRecovery(0.05);
        BoneTransformCache.beginFrame();
        for (ClientPredictionManager.Entry expired : PREDICTIONS.tickAndCollectExpired()) {
            rollbackPrediction(expired);
        }
        for (var scene : List.copyOf(ACTIVE.values())) {
            try {
                scene.tick(client.player);
            } catch (RuntimeException error) {
                scene.cancel();
                LOGGER.error("Interactive animation failed on the client", error);
            }
        }
        ACTIVE.values().removeIf(ClientScene::closed);
        refreshBoneSubscriptions();

        // A08/A09/A16/C01-C03: Group all active scene layers per entity, compose deterministically, and publish immutable snapshots
        Map<Integer, RenderPoseSnapshot> extracted = ACTIVE.isEmpty() ? Map.of() : new HashMap<>();
        if (!ACTIVE.isEmpty()) {
            long nextRev = RenderSnapshotStore.revision() + 1L;
            Map<Integer, List<EntityLayerEntry>> grouped = new HashMap<>();
            for (ClientScene scene : ACTIVE.values()) {
                scene.collectEntitySamples(grouped);
            }
            for (var entry : grouped.entrySet()) {
                RenderPoseSnapshot composedSnapshot = composeRenderSnapshot(entry.getKey(), entry.getValue(), nextRev);
                if (composedSnapshot != null) {
                    extracted.put(entry.getKey(), composedSnapshot);
                }
            }
        }
        RenderSnapshotStore.publish(extracted);
        SceneDiagnostics.recordClientTick(ACTIVE.size(), extracted.size(), System.nanoTime() - t0);
    }

    record EntityLayerEntry(ClientScene scene, ClientActor actor) {}

    /** Composes all active scene layers for one entity into a single immutable {@link RenderPoseSnapshot}. */
    static RenderPoseSnapshot composeRenderSnapshot(int entityId, List<EntityLayerEntry> entries, long revision) {
        if (entries == null || entries.isEmpty()) return null;
        entries.sort(java.util.Comparator.comparingInt(e -> e.scene().layer().layerOrder()));
        List<PoseLayerCompositor.LayerSample> samples = new ArrayList<>(entries.size());
        for (EntityLayerEntry entry : entries) {
            samples.add(toLayerSample(entry.scene(), entry.actor()));
        }
        PoseLayerCompositor.ComposedPose composed = PoseLayerCompositor.compose(samples);
        if (composed == null) return null;
        EntityLayerEntry base = entries.get(0);
        boolean anyPhysical = false;
        for (EntityLayerEntry entry : entries) {
            if (entry.actor().physical() && entry.scene().layer().mask().controlsRootMotion()) {
                anyPhysical = true;
                break;
            }
        }
        return new RenderPoseSnapshot(
                entityId, base.scene().sessionId(), base.actor().role(), anyPhysical,
                composed.rootPose(), composed.rootWeight(), composed.boneWeight(),
                composed.bones(), composed.bends(), composed.ikOverrides(), revision);
    }

    /** Lock-free, thread-safe read of the latest extracted render pose snapshot for {@code entityId} (A08/A09/C03). */
    public static RenderPoseSnapshot snapshot(int entityId) {
        return RenderSnapshotStore.get(entityId);
    }

    private static void refreshBoneSubscriptions() {
        if (ACTIVE.isEmpty()) {
            BoneTransformCache.clear();
            return;
        }
        Map<Integer, Set<String>> entityBones = new HashMap<>();
        for (ClientScene scene : ACTIVE.values()) {
            scene.collectSubscribedEntities(entityBones);
        }
        BoneTransformCache.setDetailedSubscriptions(entityBones);
    }

    private static void updateWorld(Minecraft client) {
        if (client.level == world && (world == null || client.getConnection() != null)) return;
        var old = List.copyOf(ACTIVE.values());
        ACTIVE.clear();
        PREDICTIONS.clear();
        RenderSnapshotStore.clear();
        SceneCamera.resetRecovery();
        world = client.level;
        old.forEach(ClientScene::cancel);
        BoneTransformCache.clear();
        AnimationControls.purgeRemoved();
    }

    /**
     * Resolves the active {@link ClientActor} for {@code entity}. When multiple layered scenes
     * concurrently animate the same entity, composes them cleanly via {@link PoseLayerCompositor} (A16).
     */
    public static ClientActor actor(Entity entity, float partialTick) {
        ClientActor first = null;
        ClientScene firstScene = null;
        List<PoseLayerCompositor.LayerSample> multi = null;
        for (var scene : ACTIVE.values()) {
            ClientActor actor = scene.actor(entity, partialTick);
            if (actor == null) continue;
            if (first == null) {
                first = actor;
                firstScene = scene;
            } else {
                if (multi == null) {
                    multi = new ArrayList<>(4);
                    multi.add(toLayerSample(firstScene, first));
                }
                multi.add(toLayerSample(scene, actor));
            }
        }
        if (first == null) return null;
        if (multi == null) {
            if (isDefaultBaseLayer(firstScene.layer())) return first;
            multi = List.of(toLayerSample(firstScene, first));
        }

        PoseLayerCompositor.ComposedPose composed = PoseLayerCompositor.compose(multi);
        if (composed == null) return first;
        Map<String, BoneTrack> mergedTracks = new LinkedHashMap<>(composed.bones().size());
        composed.bones().forEach((bone, pose) ->
                mergedTracks.put(bone, BoneTrack.constant(pose, composed.bends().get(bone))));
        BlendEvaluator.Weights weights = new BlendEvaluator.Weights(
                composed.rootWeight(), composed.boneWeight(), first.blend().camera(), 1.0F, null);
        return new ClientActor(first.role(), first.visual(), first.bound(), first.physical(),
                composed.rootPose(), first.seconds(), mergedTracks, first.missing(),
                weights, composed.ikOverrides(), first.molangContext());
    }

    private static boolean isDefaultBaseLayer(com.kltyton.interactiveanimation.api.SceneLayer.Config layer) {
        if (layer == null) return true;
        var mask = layer.mask();
        return layer.layerOrder() == 0
                && layer.mode() == com.kltyton.interactiveanimation.api.SceneLayer.BlendMode.OVERRIDE
                && Math.abs(layer.weight() - 1.0F) < 1.0e-5F
                && !layer.additiveRoot()
                && mask.allBonesByDefault()
                && mask.excludedBones().isEmpty()
                && mask.controlsRootMotion();
    }

    private static PoseLayerCompositor.LayerSample toLayerSample(ClientScene scene, ClientActor actor) {
        Map<String, BoneTrack.Pose> bones = new LinkedHashMap<>(actor.bones().size());
        Map<String, Vec3> bends = new LinkedHashMap<>();
        actor.bones().forEach((bone, track) -> {
            bones.put(bone, actor.sampleBone(bone, track));
            if (track.hasBend()) {
                bends.put(bone, actor.sampleBend(bone, track));
            }
        });
        return new PoseLayerCompositor.LayerSample(scene.layer(), actor.pose(),
                actor.rootBlendWeight(), actor.boneBlendWeight(), bones, bends, actor.ikOverrides());
    }

    public static Entity subjectFor(Entity participant, String role) {
        if (participant == null || role == null) return null;
        for (var scene : ACTIVE.values()) {
            Entity subject = scene.subjectFor(participant, role);
            if (subject != null) return subject;
        }
        return null;
    }

    public static List<ClientActor> extras(float partialTick, Predicate<Entity> submitted) {
        var visible = new ArrayList<ClientActor>();
        for (var scene : ACTIVE.values()) scene.collectExtras(visible, partialTick, submitted);
        return visible;
    }

    public static ClientScene.CameraPose camera(Entity player, float partialTick) {
        for (var scene : ACTIVE.values()) {
            var camera = scene.camera(player, partialTick);
            if (camera != null) return camera;
        }
        return null;
    }
}
