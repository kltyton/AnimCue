package com.kltyton.bedrockruntime.client.particle.access;

import com.kltyton.bedrockruntime.client.particle.api.ParticleEmitterAttachable;
import net.minecraft.world.entity.Entity;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public interface IEntity extends ParticleEmitterAttachable {
    static IEntity of(Entity entity) { throw new UnsupportedOperationException(); }
}
