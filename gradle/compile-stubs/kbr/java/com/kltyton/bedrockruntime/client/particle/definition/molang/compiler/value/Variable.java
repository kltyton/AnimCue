package com.kltyton.bedrockruntime.client.particle.definition.molang.compiler.value;

import com.kltyton.bedrockruntime.client.particle.api.MolangInstance;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public final class Variable {
    public native double get(MolangInstance instance);
}
