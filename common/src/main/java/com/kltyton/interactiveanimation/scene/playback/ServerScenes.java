package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneComposition;
import com.kltyton.interactiveanimation.api.SceneDiagnostics;
import com.kltyton.interactiveanimation.api.SceneEvents;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.ScenePriority;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.SceneTransaction;
import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.compat.ecosystem.EcosystemCompatBootstrap;
import com.kltyton.interactiveanimation.scene.composition.CompositeSceneRuntime;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

public final class ServerScenes {
    private static final Map<MinecraftServer, List<ServerScene>> SCENES = new HashMap<>();
    private static final Map<MinecraftServer, List<CompositeSceneRuntime>> COMPOSITES = new HashMap<>();
    private static SceneTransport transport;
    private static boolean reloadListenerRegistered;

    private ServerScenes() {}

    public static void install(SceneTransport sender) {
        if (transport != null) throw new IllegalStateException("Scene transport already present");
        transport = sender;
        EcosystemCompatBootstrap.initialize();
        if (!reloadListenerRegistered) {
            reloadListenerRegistered = true;
            SceneAssets.addReloadListener(ServerScenes::onDefinitionsReloaded);
        }
    }

    public static SceneHandle play(SceneSubject subject, SceneId id, Bindings bindings, PlaybackOptions options) {
        if (!(subject.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            throw new IllegalStateException("Start a networked scene on the server thread");
        }
        if (!subject.valid().getAsBoolean()) throw new IllegalArgumentException("Inactive primary animation subject");
        if (transport == null) throw new IllegalStateException("Scene networking has not been initialized");

        var scenes = SCENES.computeIfAbsent(level.getServer(), ignored -> new ArrayList<>());
        var scene = new ServerScene(level, subject, SceneAssets.server(id), bindings, options, transport);
        ScenePriority.Config incomingPriority = options.advanced().priority();

        List<ServerScene> conflicts = new ArrayList<>();
        for (ServerScene existing : scenes) {
            if (existing.conflicts(scene)) {
                if (!incomingPriority.canPreempt(existing.priority())) {
                    throw new IllegalStateException("A bound entity already belongs to a playing scene");
                }
                conflicts.add(existing);
            }
        }
        for (ServerScene preempted : conflicts) {
            preempted.preempt();
        }
        scenes.removeIf(ServerScene::closed);

        scenes.add(scene);
        scene.start();
        return scene;
    }

    /**
     * Atomic transactional scene launch (A01): preflights all participants, conflicts, priority,
     * and carrier before preempting any existing scene or acquiring any lease. Rolls back cleanly
     * with zero leaked leases if anything fails.
     */
    public static SceneTransaction.Receipt playTransactional(SceneSubject subject, SceneId id,
                                                             Bindings bindings, PlaybackOptions options) {
        UUID txId = UUID.randomUUID();
        long tick = (subject != null && subject.level() != null) ? subject.level().getGameTime() : 0L;
        if (subject == null || !(subject.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return rollback(txId, id, SceneTransaction.AbortReason.WRONG_THREAD, "Must start on server thread", tick);
        }
        if (transport == null) {
            return rollback(txId, id, SceneTransaction.AbortReason.NETWORK_UNAVAILABLE, "Scene transport not initialized", tick);
        }
        if (!subject.valid().getAsBoolean()) {
            return rollback(txId, id, SceneTransaction.AbortReason.INVALID_SUBJECT, "Inactive primary subject", tick);
        }
        PlaybackOptions opts = options == null ? PlaybackOptions.DEFAULT : options;
        if (opts.carrier() != null && (!opts.carrier().isAlive() || opts.carrier().isRemoved() || opts.carrier().level() != level)) {
            return rollback(txId, id, SceneTransaction.AbortReason.CARRIER_UNAVAILABLE, "Unavailable scene carrier", tick);
        }
        SceneDefinition definition;
        try {
            definition = SceneAssets.server(id);
        } catch (IllegalArgumentException missing) {
            return rollback(txId, id, SceneTransaction.AbortReason.UNKNOWN_SCENE, missing.getMessage(), tick);
        }

        SceneEvents.emit(new SceneEvents.Event(SceneEvents.Type.TX_BEGIN, null, id, tick, 0.0, txId.toString(), null));
        ServerScene candidate;
        try {
            candidate = new ServerScene(level, subject, definition, bindings, opts, transport);
        } catch (IllegalArgumentException invalid) {
            String msg = invalid.getMessage() == null ? "" : invalid.getMessage();
            SceneTransaction.AbortReason reason = msg.contains("networking")
                    ? SceneTransaction.AbortReason.MISSING_CLIENT_NETWORK
                    : msg.contains("duplicate")
                    ? SceneTransaction.AbortReason.DUPLICATE_ENTITY
                    : SceneTransaction.AbortReason.UNAVAILABLE_ENTITY;
            return rollback(txId, id, reason, msg, tick);
        }

        var scenes = SCENES.computeIfAbsent(level.getServer(), ignored -> new ArrayList<>());
        ScenePriority.Config incomingPriority = opts.advanced().priority();
        List<ServerScene> conflicts = new ArrayList<>();
        for (ServerScene existing : scenes) {
            if (existing.conflicts(candidate)) {
                if (!incomingPriority.canPreempt(existing.priority())) {
                    return rollback(txId, id, SceneTransaction.AbortReason.PRIORITY_REJECTED,
                            "Entity already owned by higher-or-equal priority scene " + existing.sceneId(), tick);
                }
                conflicts.add(existing);
            }
        }

        // Preflight alignment/path checks BEFORE preempting existing scenes!
        SceneTransaction.AbortReason preflightError = candidate.preflightAlignment();
        if (preflightError != SceneTransaction.AbortReason.NONE) {
            return rollback(txId, id, preflightError, "Preflight alignment/path validation failed", tick);
        }

        // Commit phase: preempt conflicting lower-priority scenes and start atomically.
        for (ServerScene preempted : conflicts) {
            preempted.preempt();
        }
        scenes.removeIf(ServerScene::closed);
        scenes.add(candidate);
        try {
            candidate.start();
            if (candidate.closed()) {
                scenes.remove(candidate);
                return rollback(txId, id, SceneTransaction.AbortReason.ALIGNMENT_FAILED,
                        "Scene aborted during initial start tick", tick);
            }
            SceneEvents.emit(SceneEvents.Type.TX_COMMIT, candidate, tick, 0.0, txId.toString());
            return SceneTransaction.Receipt.committed(txId, candidate, tick);
        } catch (RuntimeException error) {
            candidate.cancel();
            scenes.remove(candidate);
            return rollback(txId, id, SceneTransaction.AbortReason.EXCEPTION, error.getMessage(), tick);
        }
    }

    private static SceneTransaction.Receipt rollback(UUID txId, SceneId id, SceneTransaction.AbortReason reason,
                                                     String detail, long tick) {
        SceneEvents.emit(new SceneEvents.Event(SceneEvents.Type.TX_ROLLBACK, null, id, tick, 0.0,
                reason + ": " + detail, null));
        return SceneTransaction.Receipt.rolledBack(txId, id, reason, detail, tick);
    }

    /** Launches and tracks a composite scene plan (sequence / parallel / nested) (A17). */
    public static SceneComposition.Handle playComposite(SceneSubject subject, SceneComposition.Plan plan,
                                                        Bindings bindings, PlaybackOptions options) {
        Objects.requireNonNull(plan, "plan");
        if (!(subject.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            throw new IllegalStateException("Start a composite scene on the server thread");
        }
        var runtime = new CompositeSceneRuntime(plan, subject, bindings, options, ServerScenes::play);
        COMPOSITES.computeIfAbsent(level.getServer(), ignored -> new ArrayList<>()).add(runtime);
        runtime.start();
        return runtime;
    }

    public static void handleClientPacket(ServerPlayer player, SceneClientPacket packet) {
        if (player == null || packet == null) return;
        MinecraftServer server = player.level() instanceof ServerLevel sl ? sl.getServer() : null;
        if (server == null) return;
        if (packet.type() == SceneClientPacket.Type.INPUT_EVENT) {
            List<ServerScene> scenes = SCENES.get(server);
            if (scenes == null) return;
            for (ServerScene scene : List.copyOf(scenes)) {
                if (packet.correlationId().equals(scene.sessionId())) {
                    scene.handleClientInput(player, packet.inputKey(), packet.action());
                    break;
                }
            }
        }
    }

    public static void rejectPrediction(ServerPlayer player, UUID predictionId) {
        if (player == null || predictionId == null || transport == null || !transport.available(player)) return;
        transport.send(player, ScenePacket.rejectPrediction(predictionId));
    }

    public static void tick(MinecraftServer server) {
        long t0 = System.nanoTime();
        List<ServerScene> scenes = SCENES.get(server);
        if (scenes != null) {
            for (ServerScene scene : List.copyOf(scenes)) scene.tick();
            scenes.removeIf(ServerScene::closed);
            if (scenes.isEmpty()) SCENES.remove(server);
        }
        List<CompositeSceneRuntime> composites = COMPOSITES.get(server);
        if (composites != null) {
            for (CompositeSceneRuntime composite : List.copyOf(composites)) composite.tick(0.05);
            composites.removeIf(CompositeSceneRuntime::isClosed);
            if (composites.isEmpty()) COMPOSITES.remove(server);
        }
        int activeCount = scenes == null ? 0 : scenes.size();
        SceneDiagnostics.recordServerTick(activeCount, System.nanoTime() - t0);
    }

    /** Synchronizes full active scene state (including props) when a viewer starts tracking a participant (A06). */
    public static void onEntityStartTracking(ServerPlayer viewer, Entity tracked) {
        if (viewer == null || tracked == null) return;
        MinecraftServer server = viewer.level() instanceof ServerLevel sl ? sl.getServer() : null;
        List<ServerScene> scenes = server == null ? null : SCENES.get(server);
        if (scenes == null) return;
        for (ServerScene scene : List.copyOf(scenes)) {
            if (scene.involvesEntity(tracked)) {
                scene.syncViewerNow(viewer);
            }
        }
    }

    /** Handles participant or subject death immediately without waiting for next tick (A07). */
    public static void onEntityDeath(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel sl)) return;
        List<ServerScene> scenes = SCENES.get(sl.getServer());
        if (scenes == null) return;
        for (ServerScene scene : List.copyOf(scenes)) {
            if (scene.involvesEntity(entity)) {
                scene.handleEntityLifecycleEvent(entity, SceneRecovery.Reason.DEATH);
            }
        }
        scenes.removeIf(ServerScene::closed);
    }

    /** Handles explicit entity teleportation lifecycle notifications (A07). */
    public static void onEntityTeleport(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel sl)) return;
        List<ServerScene> scenes = SCENES.get(sl.getServer());
        if (scenes == null) return;
        for (ServerScene scene : List.copyOf(scenes)) {
            if (scene.involvesEntity(entity)) {
                scene.handleEntityLifecycleEvent(entity, SceneRecovery.Reason.TELEPORT);
            }
        }
        scenes.removeIf(ServerScene::closed);
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        if (player == null) return;
        MinecraftServer server = player.level() instanceof ServerLevel sl ? sl.getServer() : null;
        List<ServerScene> scenes = server == null ? null : SCENES.get(server);
        if (scenes != null) {
            for (ServerScene scene : List.copyOf(scenes)) {
                scene.handlePlayerEvent(player, SceneRecovery.Reason.DISCONNECT);
            }
            scenes.removeIf(ServerScene::closed);
        }
        AnimationControls.releaseAll(player);
    }

    public static void onPlayerDimensionChange(ServerPlayer player) {
        if (player == null) return;
        MinecraftServer server = player.level() instanceof ServerLevel sl ? sl.getServer() : null;
        List<ServerScene> scenes = server == null ? null : SCENES.get(server);
        if (scenes != null) {
            for (ServerScene scene : List.copyOf(scenes)) {
                scene.handlePlayerEvent(player, SceneRecovery.Reason.DIMENSION_CHANGE);
            }
            scenes.removeIf(ServerScene::closed);
        }
    }

    public static void onPlayerRespawn(ServerPlayer player) {
        if (player == null) return;
        AnimationControls.releaseAll(player);
        AnimationControls.purgeRemoved();
    }

    public static void onChunkUnload(ServerLevel level, ChunkPos chunkPos) {
        if (level == null || chunkPos == null) return;
        List<ServerScene> scenes = SCENES.get(level.getServer());
        if (scenes == null) return;
        for (ServerScene scene : List.copyOf(scenes)) {
            scene.handleChunkUnload(level, chunkPos);
        }
        scenes.removeIf(ServerScene::closed);
    }

    /** Safely migrates or aborts active scenes when server definitions hot-reload (A19). */
    public static void onDefinitionsReloaded(Map<SceneId, SceneDefinition> updatedDefinitions) {
        if (updatedDefinitions == null) return;
        for (var entry : List.copyOf(SCENES.entrySet())) {
            MinecraftServer server = entry.getKey();
            List<ServerScene> scenes = entry.getValue();
            if (server == null || scenes == null) continue;
            Runnable task = () -> {
                for (ServerScene scene : List.copyOf(scenes)) {
                    scene.migrateOnReload(updatedDefinitions);
                }
                scenes.removeIf(ServerScene::closed);
            };
            if (server.isSameThread()) {
                task.run();
            } else {
                server.execute(task);
            }
        }
    }

    public static void shutdown(MinecraftServer server) {
        var composites = COMPOSITES.remove(server);
        if (composites != null) composites.forEach(CompositeSceneRuntime::cancel);
        var scenes = SCENES.remove(server);
        if (scenes != null) scenes.forEach(ServerScene::cancel);
        AnimationControls.purgeRemoved();
    }
}
