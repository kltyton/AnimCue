package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.mixin.client.PalMoreClientAnimationsAccessor;
import com.kltyton.playeranimationlibrarymorerotation.PalMoreAnimationController;
import dev.kosmx.playerAnim.core.impl.event.EventResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Client-only optional PALMore player particle keyframe bridge for 1.20.1 targets. */
final class PalMoreClientParticleBridge {
    private static final ResourceLocation FALLBACK_ANIM_ID =
            new ResourceLocation("interactive_animation", "scene");

    private PalMoreClientParticleBridge() {}

    static boolean dispatch(Object sceneKey, Entity sourceEntity, float animationTick,
                            String effect, String locator, String script) {
        if (!(sourceEntity instanceof Player player)) return false;

        ResourceLocation animId = resolveAnimationId(sceneKey);
        String safeLocator = locator == null ? "" : locator;
        String safeScript = script == null ? "" : script;
        var data = new PalMoreAnimationController.ParticleKeyframeData(
                animationTick, effect, safeLocator, safeScript);
        var ctx = new PalMoreAnimationController.ParticleKeyframeContext(
                animationTick, player, animId, data);

        for (PalMoreAnimationController controller : orderedControllers(effect)) {
            var handler = controller.particleKeyframeHandler();
            if (handler == null) continue;
            EventResult result = handler.handle(ctx);
            if (result != null && result != EventResult.PASS) {
                return true;
            }
        }
        return false;
    }

    static void onSceneClosed(Object sceneKey) {
        // 1.20.1 PALMore ParticleKeyframeContext is stateless (no AnimationController handle).
    }

    private static ResourceLocation resolveAnimationId(Object sceneKey) {
        if (sceneKey instanceof SceneHandle handle && handle.sceneId() != null) {
            ResourceLocation parsed = ResourceLocation.tryParse(handle.sceneId().file());
            if (parsed != null) return parsed;
        }
        return FALLBACK_ANIM_ID;
    }

    private static List<PalMoreAnimationController> orderedControllers(String effect) {
        Collection<PalMoreAnimationController> all;
        try {
            Map<?, PalMoreAnimationController> map = PalMoreClientAnimationsAccessor.animcue$controllers();
            all = map != null ? map.values() : List.of(PalMoreAnimationController.DEFAULT);
        } catch (AssertionError | LinkageError ignored) {
            all = List.of(PalMoreAnimationController.DEFAULT);
        }
        String namespace = PalMoreParticleCompat.extractNamespace(effect);
        List<PalMoreAnimationController> matching = new ArrayList<>();
        List<PalMoreAnimationController> others = new ArrayList<>();
        PalMoreAnimationController fallbackDefault = null;
        for (PalMoreAnimationController controller : all) {
            if (controller == null || controller.particleKeyframeHandler() == null) continue;
            if (controller == PalMoreAnimationController.DEFAULT
                    || PalMoreAnimationController.DEFAULT_ID.equals(controller.id())) {
                fallbackDefault = controller;
            } else if (!namespace.isEmpty() && namespace.equals(controller.id().getNamespace())) {
                matching.add(controller);
            } else {
                others.add(controller);
            }
        }
        List<PalMoreAnimationController> ordered = new ArrayList<>(matching.size() + others.size() + 1);
        ordered.addAll(matching);
        ordered.addAll(others);
        if (fallbackDefault != null) ordered.add(fallbackDefault);
        return ordered;
    }
}
