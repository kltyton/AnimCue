package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.platform.PlatformMods;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Classloading-safe client fallback for SimpleBedrockModel 2.6.0+ world particle emitters. */
public final class SbmParticleCompat {
    private static volatile boolean particleApiAvailable = true;

    private SbmParticleCompat() {}

    public static boolean spawn(Level level, Vec3 position, String effect) {
        if (!particleApiAvailable || level == null || !level.isClientSide() || position == null
                || effect == null || effect.indexOf(':') <= 0 || !PlatformMods.isLoaded("simplebedrockmodel")) {
            return false;
        }
        try {
            return SbmClientParticleBridge.spawn(level, position, effect);
        } catch (LinkageError unavailable) {
            particleApiAvailable = false;
            return false;
        }
    }
}
