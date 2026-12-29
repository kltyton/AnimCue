package com.kltyton.bedrockruntime.client.particle.runtime;

import com.kltyton.bedrockruntime.client.particle.api.ParticleEmitterAttachable;
import com.kltyton.bedrockruntime.client.particle.definition.molang.MolangExp;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public class ParticleEmitter {
    public ParticleEmitter(Level level, Vec3 pos, Identifier id, MolangExp expression, ParticleEmitterAttachable actor) {
        throw new UnsupportedOperationException();
    }
}
