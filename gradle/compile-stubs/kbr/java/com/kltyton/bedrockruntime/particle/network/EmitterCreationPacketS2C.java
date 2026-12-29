package com.kltyton.bedrockruntime.particle.network;

import com.kltyton.bedrockruntime.client.particle.definition.molang.MolangExp;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public final class EmitterCreationPacketS2C {
    public static native void sendToClient(ServerPlayer player, Identifier id, Vector3f pos, MolangExp expression, Entity actor);
}
