package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.platform.PlatformMods;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Dedicated-server-safe optional compatibility gate for PlayerAnimationLibraryMoreRotation (PALMore)
 * player particle keyframe dispatch.
 *
 * <p>Never imports {@code com.kltyton.playeranimationlibrarymorerotation.*} or client classes directly so
 * dedicated servers and environments without PALMore installed stay completely free of PALMore classloading.</p>
 */
public final class PalMoreParticleCompat {
    public static final String MOD_ID = "playeranimationlibrarymorerotation";

    private PalMoreParticleCompat() {}

    /** Returns {@code true} when PlayerAnimationLibraryMoreRotation (PALMore) is loaded. */
    public static boolean available() {
        return PlatformMods.isLoaded(MOD_ID);
    }

    /**
     * Returns {@code true} when {@code sourceEntity} is a {@link Player} and PALMore is loaded,
     * meaning player animation particle keyframes belong to PALMore rather than KBR.
     */
    public static boolean handlesPlayer(Entity sourceEntity) {
        return available() && sourceEntity instanceof Player;
    }

    /**
     * Dispatches a player animation {@code particle_effects} keyframe to PALMore on the client.
     *
     * @return {@code true} if a PALMore controller or PAL global listener handled the keyframe
     */
    public static boolean dispatchSceneParticle(Level level, Object sceneKey, Entity sourceEntity,
                                                double seconds, String effect, String locator, String script) {
        if (!available() || level == null || !level.isClientSide()
                || !(sourceEntity instanceof Player) || effect == null || effect.isBlank()) {
            return false;
        }
        return PalMoreClientParticleBridge.dispatch(sceneKey, sourceEntity, (float) (seconds * 20.0),
                effect, locator, script);
    }

    /** Marks any per-scene PALMore particle controller proxy finished when a client scene ends or branches. */
    public static void onSceneClosed(Level level, Object sceneKey) {
        if (!available() || level == null || !level.isClientSide() || sceneKey == null) {
            return;
        }
        PalMoreClientParticleBridge.onSceneClosed(sceneKey);
    }

    /** Extracts the namespace prefix from a namespaced effect ID (e.g. {@code modid:foo} -> {@code modid}). */
    public static String extractNamespace(String effect) {
        if (effect == null) return "";
        int colon = effect.indexOf(':');
        return colon > 0 ? effect.substring(0, colon) : "";
    }
}
