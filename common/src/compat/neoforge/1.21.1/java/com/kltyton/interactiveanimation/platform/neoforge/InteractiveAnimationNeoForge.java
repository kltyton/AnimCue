package com.kltyton.interactiveanimation.platform.neoforge;

import com.kltyton.interactiveanimation.scene.network.MinecraftSceneClientPayload;
import com.kltyton.interactiveanimation.scene.network.MinecraftScenePayload;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import com.kltyton.interactiveanimation.scene.playback.ServerScenes;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@Mod("interactive_animation")
public final class InteractiveAnimationNeoForge {
    public InteractiveAnimationNeoForge(IEventBus events) {
        ServerScenes.install(new SceneTransport() {
            @Override
            public boolean available(ServerPlayer player) {
                return NetworkRegistry.hasChannel(player.connection.getConnection(), ConnectionProtocol.PLAY, MinecraftScenePayload.TYPE.id());
            }

            @Override
            public void send(ServerPlayer player, ScenePacket packet) {
                PacketDistributor.sendToPlayer(player, new MinecraftScenePayload(packet));
            }
        });
        events.addListener(this::packets);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> ServerScenes.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> ServerScenes.shutdown(event.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerDisconnect(sp);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerDimensionChange(sp);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerRespawn(sp);
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel sl) ServerScenes.onChunkUnload(sl, event.getChunk().getPos());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onEntityStartTracking(sp, event.getTarget());
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent event) -> ServerScenes.onEntityDeath(event.getEntity()));
        if (FMLEnvironment.dist.isClient()) InteractiveAnimationNeoClient.register(events);
    }

    private void packets(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToClient(MinecraftScenePayload.TYPE, MinecraftScenePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> InteractiveAnimationNeoClient.receive(payload)));
        registrar.playToServer(MinecraftSceneClientPayload.TYPE, MinecraftSceneClientPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer sp) {
                        ServerScenes.handleClientPacket(sp, payload.packet());
                    }
                }));
    }
}
