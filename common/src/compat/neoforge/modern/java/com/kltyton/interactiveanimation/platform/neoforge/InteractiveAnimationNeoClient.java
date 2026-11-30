package com.kltyton.interactiveanimation.platform.neoforge;

import com.kltyton.interactiveanimation.client.input.SceneInputReporter;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.network.MinecraftSceneClientPayload;
import com.kltyton.interactiveanimation.scene.network.MinecraftScenePayload;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.SceneClientTransport;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;

final class InteractiveAnimationNeoClient {
    private InteractiveAnimationNeoClient() {}

    static void register(IEventBus events) {
        var mods = net.neoforged.fml.ModList.get();
        if (mods.isLoaded("player_animation_library")) {
            com.kltyton.interactiveanimation.client.compat.pal.PalScenes.initialize(
                    mods.isLoaded("playeranimationlibrarymorerotation"));
        }
        SceneInputReporter.install(new SceneClientTransport() {
            @Override
            public boolean available() {
                return Minecraft.getInstance().getConnection() != null;
            }

            @Override
            public void sendToServer(SceneClientPacket packet) {
                var conn = Minecraft.getInstance().getConnection();
                if (conn != null) conn.send(new ServerboundCustomPayloadPacket(new MinecraftSceneClientPayload(packet)));
            }
        });
        events.addListener((AddClientReloadListenersEvent event) -> event.addListener(
                Identifier.fromNamespaceAndPath("interactive_animation", "scenes"),
                (ResourceManagerReloadListener) ClientScenes::reload));
        events.addListener((RegisterClientPayloadHandlersEvent event) -> event.register(MinecraftScenePayload.TYPE,
                (payload, context) -> context.enqueueWork(() -> receive(payload))));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientScenes.tick(Minecraft.getInstance()));
    }

    static void receive(MinecraftScenePayload payload) {
        ClientScenes.handle(payload.scene());
    }
}
