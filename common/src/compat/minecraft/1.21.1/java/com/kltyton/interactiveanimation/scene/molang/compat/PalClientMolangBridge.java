package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.molang.MolangQueries;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.event.MolangEvent;
import com.zigythebird.playeranimcore.molang.MolangLoader;
import com.zigythebird.playeranimcore.molang.QueryBinding;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import team.unnamed.mocha.MochaEngine;
import team.unnamed.mocha.runtime.value.Function;
import team.unnamed.mocha.runtime.value.ObjectProperty;
import team.unnamed.mocha.runtime.value.Value;

/**
 * Client-only zero-reflection PAL 1.1.x + PAL extension MoLang bridge (1.21.1).
 * Invokes {@link MolangEvent#MOLANG_EVENT} once per player so all third-party PAL extension queries work automatically.
 */
final class PalClientMolangBridge {
    private static final Map<Entity, CachedBinding> BINDINGS = Collections.synchronizedMap(new WeakHashMap<>());

    private PalClientMolangBridge() {}

    static double resolveQuery(String normalizedName, MolangContext ctx) {
        Entity entity = ctx.entity();
        if (!(entity instanceof AbstractClientPlayer player)) return Double.NaN;
        CachedBinding cached = BINDINGS.computeIfAbsent(player, key -> createBinding(player));
        if (cached == null) return Double.NaN;
        try {
            float speed = (float) Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
            cached.controller.setupAnim(new AnimationData(speed, ctx.partialTick()));
            ObjectProperty property = cached.binding.getProperty(normalizedName);
            if (property == null) {
                property = cached.binding.getProperty("query." + normalizedName);
            }
            if (property == null) return Double.NaN;
            Value value = property.value();
            if (value == null) return Double.NaN;
            if (value instanceof Function<?> fn) {
                @SuppressWarnings("unchecked")
                Value result = ((Function<AnimationController>) fn).evaluate(cached.binding);
                if (result == null) return Double.NaN;
                double d = result.getAsNumber();
                return Double.isFinite(d) ? d : Double.NaN;
            }
            double d = value.getAsNumber();
            return Double.isFinite(d) ? d : Double.NaN;
        } catch (LinkageError | RuntimeException ignored) {
            return Double.NaN;
        }
    }

    private static CachedBinding createBinding(AbstractClientPlayer player) {
        try {
            PlayerAnimationController controller = new PlayerAnimationController(
                    player, (ctrl, data, setter) -> PlayState.STOP);
            MochaEngine<AnimationController> engine = MolangLoader.createBaseEngine(controller);
            QueryBinding<AnimationController> binding = new QueryBinding<>(controller);
            MolangQueries.setDefaultQueryValues(binding);
            MolangEvent.MOLANG_EVENT.invoker().registerMolangQueries(controller, engine, binding);
            return new CachedBinding(controller, binding);
        } catch (LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    private record CachedBinding(PlayerAnimationController controller, QueryBinding<AnimationController> binding) {}
}
