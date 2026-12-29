package com.kltyton.interactiveanimation.scene.molang.compat;

import software.bernie.geckolib.animation.state.ControllerState;
import software.bernie.geckolib.loading.math.MathParser;
import software.bernie.geckolib.loading.math.MolangQueries;
import software.bernie.geckolib.loading.math.value.Variable;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import it.unimi.dsi.fastutil.objects.Reference2DoubleMaps;

/**
 * Optional zero-reflection GeckoLib 5.x (1.21.11) MoLang soft bridge.
 * Passes the active {@link GeoRenderState} (scoped by {@code GeckoScenePose}) inside a lightweight
 * {@link ControllerState} so render-state-backed GeckoLib 5 custom queries evaluate cleanly.
 */
public final class GeckoMolangBridge implements MolangRegistry.MolangBridge {
    private static final ThreadLocal<GeoRenderState> ACTIVE_RENDER_STATE = new ThreadLocal<>();

    private GeckoMolangBridge() {}

    public static void install() {
        MolangRegistry.registerBridge(new GeckoMolangBridge());
    }

    public static GeoRenderState enterRenderState(GeoRenderState state) {
        GeoRenderState previous = ACTIVE_RENDER_STATE.get();
        ACTIVE_RENDER_STATE.set(state);
        return previous;
    }

    public static void exitRenderState(GeoRenderState previous) {
        if (previous == null) {
            ACTIVE_RENDER_STATE.remove();
        } else {
            ACTIVE_RENDER_STATE.set(previous);
        }
    }

    @Override
    public String modId() {
        return "geckolib";
    }

    @Override
    public int priority() {
        return 40;
    }

    @Override
    public double resolveQuery(String normalizedName, double[] args, MolangContext context) {
        Variable var = findExisting("query." + normalizedName, "q." + normalizedName);
        if (var == null) return Double.NaN;
        return safeRead(var);
    }

    @Override
    public double readVariable(String normalizedName, MolangContext context) {
        Variable var = findExisting("variable." + normalizedName, "v." + normalizedName);
        if (var == null) return Double.NaN;
        return safeRead(var);
    }

    @Override
    public void writeVariable(String normalizedName, double value, MolangContext context) {
        Variable var = findExisting("variable." + normalizedName, "v." + normalizedName);
        if (var != null) {
            var.set(value);
        }
    }

    private static double safeRead(Variable var) {
        try {
            ControllerState state = new ControllerState(
                    null, null, 0.0, 0, false, null, ACTIVE_RENDER_STATE.get(), Reference2DoubleMaps.emptyMap());
            double value = var.get(state);
            return Double.isFinite(value) ? value : Double.NaN;
        } catch (RuntimeException ignored) {
            return Double.NaN;
        }
    }

    private static Variable findExisting(String primary, String alias) {
        if (MolangQueries.isExistingVariable(primary)) return MathParser.getVariableFor(primary);
        if (MolangQueries.isExistingVariable(alias)) return MathParser.getVariableFor(alias);
        return null;
    }
}
