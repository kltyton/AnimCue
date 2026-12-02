package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.mixin.client.PalMoreClientAnimationsAccessor;
import com.kltyton.playeranimationlibrarymorerotation.PalMoreAnimationController;
import com.kltyton.playeranimationlibrarymorerotation.client.PalMoreClientAnimations;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.animation.keyframe.event.CustomKeyFrameEvents;
import com.zigythebird.playeranimcore.animation.keyframe.event.data.ParticleKeyframeData;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.event.EventResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;

/** Client-only optional PALMore player particle keyframe bridge for 1.21.1 targets. */
final class PalMoreClientParticleBridge {
    private static final Map<Object, Map<Integer, PalSceneParticleController>> SCENE_CONTROLLERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PalMoreClientParticleBridge() {}

    static boolean dispatch(Object sceneKey, Entity sourceEntity, float animationTick,
                            String effect, String locator, String script) {
        if (!(sourceEntity instanceof AbstractClientPlayer clientPlayer)) return false;

        AnimationController animController = resolveController(sceneKey, clientPlayer);
        if (animController == null) return false;

        String safeLocator = locator == null ? "" : locator;
        String safeScript = script == null ? "" : script;
        ParticleKeyframeData data = new ParticleKeyframeData(animationTick, effect, safeLocator, safeScript);
        AnimationData animData = new AnimationData(0.0F, 0.0F);
        var ctx = new PalMoreAnimationController.ParticleKeyframeContext(
                animationTick, clientPlayer, animController, data, animData);

        for (PalMoreAnimationController controller : orderedControllers(effect)) {
            var handler = controller.particleKeyframeHandler();
            if (handler == null) continue;
            EventResult result = handler.handle(ctx);
            if (result != null && result != EventResult.PASS) {
                return true;
            }
        }

        EventResult global = CustomKeyFrameEvents.PARTICLE_KEYFRAME_EVENT.invoker()
                .handle(animationTick, animController, data, animData);
        return global != null && global != EventResult.PASS;
    }

    static void onSceneClosed(Object sceneKey) {
        Map<Integer, PalSceneParticleController> controllers = SCENE_CONTROLLERS.remove(sceneKey);
        if (controllers == null) return;
        for (PalSceneParticleController controller : controllers.values()) {
            controller.markFinished();
        }
    }

    private static AnimationController resolveController(Object sceneKey, AbstractClientPlayer player) {
        if (sceneKey == null) {
            return PalMoreClientAnimations.getController(player);
        }
        Map<Integer, PalSceneParticleController> perEntity;
        synchronized (SCENE_CONTROLLERS) {
            perEntity = SCENE_CONTROLLERS.computeIfAbsent(sceneKey, ignored -> new ConcurrentHashMap<>());
        }
        return perEntity.computeIfAbsent(player.getId(), ignored -> new PalSceneParticleController(player));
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

    private static final class PalSceneParticleController extends PlayerAnimationController {
        private volatile boolean finished;

        PalSceneParticleController(AbstractClientPlayer player) {
            super(player, (controller, state, setter) -> PlayState.STOP);
        }

        void markFinished() {
            this.finished = true;
        }

        @Override
        public boolean hasAnimationFinished() {
            return this.finished;
        }
    }
}
