package com.kltyton.interactiveanimation.scene.playback;

import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.data.ParticleEffectDefinition;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.resource.ParticleDefinitionLoader;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.world.WorldEmitterManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class SbmClientParticleBridge {
    private SbmClientParticleBridge() {}

    static boolean spawn(Level level, Vec3 position, String effect) {
        if (!(level instanceof ClientLevel clientLevel)) return false;
        ResourceLocation id = ResourceLocation.tryParse(effect);
        if (id == null) return false;
        ParticleEffectDefinition definition = ParticleDefinitionLoader.getInstance().getDefinition(id);
        if (definition == null) return false;
        WorldEmitterManager.getInstance().addEmitter(clientLevel, position, Vec3.ZERO, definition);
        return true;
    }
}
