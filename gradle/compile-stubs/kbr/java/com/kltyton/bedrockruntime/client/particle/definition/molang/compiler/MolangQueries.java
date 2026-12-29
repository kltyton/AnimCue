package com.kltyton.bedrockruntime.client.particle.definition.molang.compiler;

import com.kltyton.bedrockruntime.client.particle.definition.molang.compiler.value.Variable;
import java.util.Map;
import net.minecraft.world.entity.Entity;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public final class MolangQueries {
    public static native String applyQueryAliases(String name);
    public static native boolean isExistingVariable(String name);
    public static native Variable getQueryFor(String name);
    public static native Map<String, ?> getPublicActorVariables(Entity actor);
    public static native boolean writePublicActorVariable(Entity actor, String name, Object value);
}
