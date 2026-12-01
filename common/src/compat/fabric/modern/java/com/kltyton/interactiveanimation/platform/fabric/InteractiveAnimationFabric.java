package com.kltyton.interactiveanimation.platform.fabric;

import com.kltyton.interactiveanimation.scene.network.MinecraftSceneClientPayload;
import com.kltyton.interactiveanimation.scene.network.MinecraftScenePayload;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import com.kltyton.interactiveanimation.scene.playback.ServerScenes;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class InteractiveAnimationFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(MinecraftScenePayload.TYPE, MinecraftScenePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MinecraftSceneClientPayload.TYPE, MinecraftSceneClientPayload.CODEC);

        ServerScenes.install(new SceneTransport() {
            @Override
            public boolean available(ServerPlayer player) {
                return ServerPlayNetworking.canSend(player, MinecraftScenePayload.TYPE);
            }

            @Override
            public void send(ServerPlayer player, ScenePacket packet) {
                ServerPlayNetworking.send(player, new MinecraftScenePayload(packet));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(MinecraftSceneClientPayload.TYPE, (payload, context) ->
                context.server().execute(() -> ServerScenes.handleClientPacket(context.player(), payload.packet())));
        ServerTickEvents.END_SERVER_TICK.register(ServerScenes::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(ServerScenes::shutdown);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerScenes.onPlayerDisconnect(handler.getPlayer()));
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> ServerScenes.onChunkUnload(world, chunk.getPos()));
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> ServerScenes.onEntityStartTracking(player, entity));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> ServerScenes.onEntityDeath(entity));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ServerScenes.onPlayerRespawn(newPlayer));
    }
}
