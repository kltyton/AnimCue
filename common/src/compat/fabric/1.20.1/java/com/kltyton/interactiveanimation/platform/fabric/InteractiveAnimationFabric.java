package com.kltyton.interactiveanimation.platform.fabric;

import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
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
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class InteractiveAnimationFabric implements ModInitializer {
    static final ResourceLocation CHANNEL = new ResourceLocation("interactive_animation", "scene");
    static final ResourceLocation CLIENT_CHANNEL = new ResourceLocation("interactive_animation", "scene_input");

    @Override
    public void onInitialize() {
        ServerScenes.install(new SceneTransport() {
            @Override
            public boolean available(ServerPlayer player) {
                return ServerPlayNetworking.canSend(player, CHANNEL);
            }

            @Override
            public void send(ServerPlayer player, ScenePacket packet) {
                var buffer = PacketByteBufs.create();
                packet.write(buffer);
                ServerPlayNetworking.send(player, CHANNEL, buffer);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(CLIENT_CHANNEL, (server, player, handler, buffer, response) -> {
            SceneClientPacket packet = SceneClientPacket.read(buffer);
            server.execute(() -> ServerScenes.handleClientPacket(player, packet));
        });
        ServerTickEvents.END_SERVER_TICK.register(ServerScenes::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(ServerScenes::shutdown);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerScenes.onPlayerDisconnect(handler.getPlayer()));
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> ServerScenes.onChunkUnload(world, chunk.getPos()));
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> ServerScenes.onEntityStartTracking(player, entity));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> ServerScenes.onEntityDeath(entity));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ServerScenes.onPlayerRespawn(newPlayer));
    }
}
