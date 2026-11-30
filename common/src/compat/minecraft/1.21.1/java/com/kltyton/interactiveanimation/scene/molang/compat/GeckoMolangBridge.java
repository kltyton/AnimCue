package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import software.bernie.geckolib.loading.math.MathParser;
import software.bernie.geckolib.loading.math.MolangQueries;
import software.bernie.geckolib.loading.math.value.Variable;

/**
 * Optional zero-reflection GeckoLib 4.9+ (1.21.1) MoLang soft bridge.
 * Checks {@link MolangQueries#isExistingVariable(String)} before lookup so unknown keys never allocate globals.
 */
public final class GeckoMolangBridge implements MolangRegistry.MolangBridge {
    private GeckoMolangBridge() {}

    public static void install() {
        MolangRegistry.registerBridge(new GeckoMolangBridge());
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
        double value = var.get();
        return Double.isFinite(value) ? value : Double.NaN;
    }

    @Override
    public double readVariable(String normalizedName, MolangContext context) {
        Variable var = findExisting("variable." + normalizedName, "v." + normalizedName);
        if (var == null) return Double.NaN;
        double value = var.get();
        return Double.isFinite(value) ? value : Double.NaN;
    }

    @Override
    public void writeVariable(String normalizedName, double value, MolangContext context) {
        Variable var = findExisting("variable." + normalizedName, "v." + normalizedName);
        if (var != null) {
            var.set(value);
        }
    }

    private static Variable findExisting(String primary, String alias) {
        if (MolangQueries.isExistingVariable(primary)) return MathParser.getVariableFor(primary);
        if (MolangQueries.isExistingVariable(alias)) return MathParser.getVariableFor(alias);
        return null;
    }
}
