package com.kltyton.interactiveanimation.platform.forge;

import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.SceneTransport;
import com.kltyton.interactiveanimation.scene.playback.ServerScenes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod("interactive_animation")
public final class InteractiveAnimationForge {
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("interactive_animation", "scene"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    public InteractiveAnimationForge() {
        CHANNEL.messageBuilder(ScenePacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ScenePacket::write).decoder(ScenePacket::read)
                .consumerMainThread((scene, context) -> InteractiveAnimationForgeClient.receive(scene)).add();
        CHANNEL.messageBuilder(SceneClientPacket.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SceneClientPacket::write).decoder(SceneClientPacket::read)
                .consumerMainThread((packet, context) -> {
                    ServerPlayer sender = context.get().getSender();
                    if (sender != null) ServerScenes.handleClientPacket(sender, packet);
                }).add();

        ServerScenes.install(new SceneTransport() {
            @Override
            public boolean available(ServerPlayer player) {
                return CHANNEL.isRemotePresent(player.connection.connection);
            }

            @Override
            public void send(ServerPlayer player, ScenePacket packet) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) ServerScenes.tick(event.getServer());
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> ServerScenes.shutdown(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerDisconnect(sp);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerDimensionChange(sp);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onPlayerRespawn(sp);
        });
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel sl) ServerScenes.onChunkUnload(sl, event.getChunk().getPos());
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer sp) ServerScenes.onEntityStartTracking(sp, event.getTarget());
        });
        MinecraftForge.EVENT_BUS.addListener((LivingDeathEvent event) -> ServerScenes.onEntityDeath(event.getEntity()));
    }
}
