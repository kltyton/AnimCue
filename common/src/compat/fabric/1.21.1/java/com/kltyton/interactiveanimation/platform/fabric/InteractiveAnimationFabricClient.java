package com.kltyton.interactiveanimation.platform.fabric;

import com.kltyton.interactiveanimation.client.input.SceneInputReporter;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.network.MinecraftSceneClientPayload;
import com.kltyton.interactiveanimation.scene.network.MinecraftScenePayload;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.SceneClientTransport;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class InteractiveAnimationFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var mods = net.fabricmc.loader.api.FabricLoader.getInstance();
        if (mods.isModLoaded("player_animation_library")) {
            com.kltyton.interactiveanimation.client.compat.pal.PalScenes.initialize(
                    mods.isModLoaded("playeranimationlibrarymorerotation"));
        }
        SceneInputReporter.install(new SceneClientTransport() {
            @Override
            public boolean available() {
                return ClientPlayNetworking.canSend(MinecraftSceneClientPayload.TYPE);
            }

            @Override
            public void sendToServer(SceneClientPacket packet) {
                ClientPlayNetworking.send(new MinecraftSceneClientPayload(packet));
            }
        });
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return ResourceLocation.fromNamespaceAndPath("interactive_animation", "scenes");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                ClientScenes.reload(manager);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(MinecraftScenePayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientScenes.handle(payload.scene())));
        ClientTickEvents.END_CLIENT_TICK.register(ClientScenes::tick);
    }
}
