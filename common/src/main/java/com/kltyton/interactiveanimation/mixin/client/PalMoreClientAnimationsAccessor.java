package com.kltyton.interactiveanimation.mixin.client;

import com.kltyton.playeranimationlibrarymorerotation.PalMoreAnimationController;
import com.kltyton.playeranimationlibrarymorerotation.client.PalMoreClientAnimations;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Conditional client-only accessor exposing PALMore's registered controller registry so AnimCue can
 * dispatch player {@code particle_effects} keyframes to PALMore without reflection.
 * Gated by {@link com.kltyton.interactiveanimation.mixin.SceneMixinPlugin} to load only when PALMore is present.
 */
@Mixin(value = PalMoreClientAnimations.class, remap = false)
public interface PalMoreClientAnimationsAccessor {
    @Accessor("CONTROLLERS")
    static Map<?, PalMoreAnimationController> animcue$controllers() {
        throw new AssertionError();
    }
}
