package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.AnimationControls;
import com.kltyton.interactiveanimation.api.Bindings;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.ScenePriority;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.compat.ecosystem.EcosystemCompatBootstrap;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

public final class ServerScenes {
    private static final Map<MinecraftServer, List<ServerScene>> SCENES = new HashMap<>();
    private static SceneTransport transport;

    private ServerScenes() {}

    public static void install(SceneTransport sender) {
        if (transport != null) throw new IllegalStateException("Scene transport already present");
        transport = sender;
        EcosystemCompatBootstrap.initialize();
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
        List<ServerScene> scenes = SCENES.get(server);
        if (scenes == null) return;
        for (ServerScene scene : List.copyOf(scenes)) scene.tick();
        scenes.removeIf(ServerScene::closed);
        if (scenes.isEmpty()) SCENES.remove(server);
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

    public static void shutdown(MinecraftServer server) {
        var scenes = SCENES.remove(server);
        if (scenes != null) scenes.forEach(ServerScene::cancel);
        AnimationControls.purgeRemoved();
    }
}
