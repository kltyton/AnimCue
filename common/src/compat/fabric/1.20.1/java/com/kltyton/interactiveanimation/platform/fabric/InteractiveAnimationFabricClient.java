package com.kltyton.interactiveanimation.platform.fabric;

import com.kltyton.interactiveanimation.client.compat.playeranim.LegacyPlayerCompat;
import com.kltyton.interactiveanimation.client.input.SceneInputReporter;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.SceneClientTransport;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class InteractiveAnimationFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LegacyPlayerCompat.initialize();
        SceneInputReporter.install(new SceneClientTransport() {
            @Override
            public boolean available() {
                return ClientPlayNetworking.canSend(InteractiveAnimationFabric.CLIENT_CHANNEL);
            }

            @Override
            public void sendToServer(SceneClientPacket packet) {
                var buf = PacketByteBufs.create();
                packet.write(buf);
                ClientPlayNetworking.send(InteractiveAnimationFabric.CLIENT_CHANNEL, buf);
            }
        });
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return new ResourceLocation("interactive_animation", "scenes");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                ClientScenes.reload(manager);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(InteractiveAnimationFabric.CHANNEL, (client, handler, buffer, response) -> {
            ScenePacket scene = ScenePacket.read(buffer);
            client.execute(() -> ClientScenes.handle(scene));
        });
        ClientTickEvents.END_CLIENT_TICK.register(ClientScenes::tick);
    }
}
