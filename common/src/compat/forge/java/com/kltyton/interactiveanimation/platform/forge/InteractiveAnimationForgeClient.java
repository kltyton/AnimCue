package com.kltyton.interactiveanimation.platform.forge;

import com.kltyton.interactiveanimation.client.compat.playeranim.LegacyPlayerCompat;
import com.kltyton.interactiveanimation.client.input.SceneInputReporter;
import com.kltyton.interactiveanimation.client.playback.ClientScenes;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.SceneClientTransport;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "interactive_animation", value = Dist.CLIENT)
public final class InteractiveAnimationForgeClient {
    private InteractiveAnimationForgeClient() {}

    static void receive(ScenePacket packet) {
        ClientScenes.handle(packet);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) ClientScenes.tick(Minecraft.getInstance());
    }

    @Mod.EventBusSubscriber(modid = "interactive_animation", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                LegacyPlayerCompat.initialize();
                SceneInputReporter.install(new SceneClientTransport() {
                    @Override
                    public boolean available() {
                        var conn = Minecraft.getInstance().getConnection();
                        return conn != null && InteractiveAnimationForge.CHANNEL.isRemotePresent(conn.getConnection());
                    }

                    @Override
                    public void sendToServer(SceneClientPacket packet) {
                        InteractiveAnimationForge.CHANNEL.sendToServer(packet);
                    }
                });
            });
        }

        @SubscribeEvent
        public static void reload(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) ClientScenes::reload);
        }
    }
}
