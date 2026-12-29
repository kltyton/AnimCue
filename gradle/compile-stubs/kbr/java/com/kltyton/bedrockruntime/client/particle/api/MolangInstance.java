package com.kltyton.bedrockruntime.client.particle.api;

import com.kltyton.bedrockruntime.client.particle.definition.molang.VariableTable;
import com.kltyton.bedrockruntime.client.particle.runtime.ParticleEmitter;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public interface MolangInstance {
    VariableTable getVars();
    Map<String, ?> getMolangContext();
    Level getLevel();
    float tickAge();
    float tickLifetime();
    double getRandom1();
    double getRandom2();
    double getRandom3();
    double getRandom4();
    Identifier getIdentity();
    Vec3 getPosition();
    Entity getAttachedEntity();
    float getInvTickRate();
    ParticleEmitter getEmitter();
}
