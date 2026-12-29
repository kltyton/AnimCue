package com.kltyton.bedrockruntime.client.particle.runtime;

import net.minecraft.resources.Identifier;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public final class MolangParticleEngine {
    public static final MolangParticleEngine INSTANCE = null;
    public native Identifier resolveParticleId(Identifier id);
    public native void addEmitter(ParticleEmitter emitter, boolean delayed);
}
