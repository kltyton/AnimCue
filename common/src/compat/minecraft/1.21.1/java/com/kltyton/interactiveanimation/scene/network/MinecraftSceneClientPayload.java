package com.kltyton.interactiveanimation.scene.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record MinecraftSceneClientPayload(SceneClientPacket packet) implements CustomPacketPayload {
    public static final Type<MinecraftSceneClientPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("interactive_animation", "scene_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MinecraftSceneClientPayload> CODEC = CustomPacketPayload.codec(
            (payload, buffer) -> payload.packet.write(buffer),
            buffer -> new MinecraftSceneClientPayload(SceneClientPacket.read(buffer)));

    @Override
    public Type<MinecraftSceneClientPayload> type() {
        return TYPE;
    }
}
