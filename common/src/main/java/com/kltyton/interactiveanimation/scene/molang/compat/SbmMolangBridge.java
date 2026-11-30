package com.kltyton.interactiveanimation.scene.molang.compat;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.molang.MolangEngineHelper;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.MochaEngine;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.MolangExpression;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value.MutableObjectBinding;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value.ObjectProperty;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value.Value;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import com.kltyton.interactiveanimation.platform.PlatformMods;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;

/**
 * Optional zero-reflection SimpleBedrockModel (SBM v1 &amp; v2) MoLang soft bridge.
 * <p>
 * Standard SBM {@code MolangEntityContext} / {@code MolangLivingContext} queries are already covered natively by
 * AnimCue's built-in MoLang engine. When an SBM-powered mod additionally binds its custom
 * {@code com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.MolangContext} via
 * {@link #bindContext(Entity, Object)}, AnimCue synchronizes {@code v.*} variables and evaluates custom
 * {@code @QueryBinding} queries directly through SBM's own compiled engine.
 */
public final class SbmMolangBridge implements MolangRegistry.MolangBridge {
    private static final Map<Entity, Object> BOUND_CONTEXTS = Collections.synchronizedMap(new WeakHashMap<>());

    private SbmMolangBridge() {}

    public static void install() {
        MolangRegistry.registerBridge(new SbmMolangBridge());
    }

    /** Associates an SBM {@code MolangContext} instance with an entity (weakly referenced). */
    public static void bindContext(Entity entity, Object sbmMolangContext) {
        if (entity == null) return;
        if (sbmMolangContext == null) {
            BOUND_CONTEXTS.remove(entity);
        } else {
            BOUND_CONTEXTS.put(entity, sbmMolangContext);
        }
    }

    /** Removes a previously bound SBM {@code MolangContext} for an entity. */
    public static void unbindContext(Entity entity) {
        if (entity != null) {
            BOUND_CONTEXTS.remove(entity);
        }
    }

    @Override
    public String modId() {
        return "simplebedrockmodel";
    }

    @Override
    public int priority() {
        return 45;
    }

    @Override
    public double resolveQuery(String normalizedName, double[] args, MolangContext context) {
        if (context == null || context.entity() == null || !PlatformMods.isLoaded("simplebedrockmodel")) {
            return Double.NaN;
        }
        Object bound = BOUND_CONTEXTS.get(context.entity());
        if (bound == null) return Double.NaN;
        return SbmRuntimeAccess.resolveQuery(bound, normalizedName, context);
    }

    @Override
    public double readVariable(String normalizedName, MolangContext context) {
        if (context == null || context.entity() == null || !PlatformMods.isLoaded("simplebedrockmodel")) {
            return Double.NaN;
        }
        Object bound = BOUND_CONTEXTS.get(context.entity());
        if (bound == null) return Double.NaN;
        return SbmRuntimeAccess.readVariable(bound, normalizedName);
    }

    @Override
    public void writeVariable(String normalizedName, double value, MolangContext context) {
        if (context == null || context.entity() == null || !PlatformMods.isLoaded("simplebedrockmodel")) {
            return;
        }
        Object bound = BOUND_CONTEXTS.get(context.entity());
        if (bound == null) return;
        SbmRuntimeAccess.writeVariable(bound, normalizedName, value);
    }

    /** Isolated inner class so SBM types are never loaded unless SBM is present and a context is bound. */
    private static final class SbmRuntimeAccess {
        private static final Map<Class<?>, Map<String, Optional<MolangExpression>>> QUERY_CACHE = new ConcurrentHashMap<>();

        static double resolveQuery(Object bound, String normalizedName, MolangContext animCtx) {
            if (!(bound instanceof com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.MolangContext<?> sbmCtx)) {
                return Double.NaN;
            }
            try {
                Map<String, Optional<MolangExpression>> perClass =
                        QUERY_CACHE.computeIfAbsent(sbmCtx.getClass(), k -> new ConcurrentHashMap<>());
                Optional<MolangExpression> compiled = perClass.computeIfAbsent(normalizedName, key -> {
                    try {
                        MochaEngine<?> engine = MolangEngineHelper.createEngine(sbmCtx);
                        MolangExpression expr = MolangEngineHelper.compileExpression(engine, "query." + key);
                        return Optional.ofNullable(expr);
                    } catch (LinkageError | RuntimeException ignored) {
                        return Optional.empty();
                    }
                });
                if (compiled.isEmpty()) return Double.NaN;
                sbmCtx.prepareEvaluation((float) animCtx.animTime());
                double value = compiled.get().evaluate(sbmCtx);
                return Double.isFinite(value) ? value : Double.NaN;
            } catch (LinkageError | RuntimeException ignored) {
                return Double.NaN;
            }
        }

        static double readVariable(Object bound, String normalizedName) {
            if (!(bound instanceof com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.MolangContext<?> sbmCtx)) {
                return Double.NaN;
            }
            try {
                MutableObjectBinding storage = sbmCtx.getVariableStorage();
                if (storage == null) return Double.NaN;
                ObjectProperty prop = storage.getProperty(normalizedName);
                if (prop == null || prop.value() == null) return Double.NaN;
                double d = prop.value().getAsNumber();
                return Double.isFinite(d) ? d : Double.NaN;
            } catch (LinkageError | RuntimeException ignored) {
                return Double.NaN;
            }
        }

        static void writeVariable(Object bound, String normalizedName, double value) {
            if (!(bound instanceof com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.MolangContext<?> sbmCtx)) {
                return;
            }
            try {
                MutableObjectBinding storage = sbmCtx.getVariableStorage();
                if (storage != null) {
                    storage.set(normalizedName, Value.of(value));
                }
            } catch (LinkageError | RuntimeException ignored) {}
        }
    }
}
