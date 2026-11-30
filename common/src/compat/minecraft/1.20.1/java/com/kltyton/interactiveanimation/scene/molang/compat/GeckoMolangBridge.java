package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import software.bernie.geckolib.core.molang.LazyVariable;
import software.bernie.geckolib.core.molang.MolangParser;

/**
 * Optional zero-reflection GeckoLib 4.x (1.20.1) MoLang soft bridge.
 * Exposes mod-registered GeckoLib {@code query.*} and {@code variable.*} entries to AnimCue expressions
 * while keeping AnimCue's actor-scoped built-ins authoritative for standard queries.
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
        LazyVariable var = findExisting("query." + normalizedName, "q." + normalizedName);
        if (var == null) return Double.NaN;
        double value = var.get();
        return Double.isFinite(value) ? value : Double.NaN;
    }

    @Override
    public double readVariable(String normalizedName, MolangContext context) {
        LazyVariable var = findExisting("variable." + normalizedName, "v." + normalizedName);
        if (var == null) return Double.NaN;
        double value = var.get();
        return Double.isFinite(value) ? value : Double.NaN;
    }

    @Override
    public void writeVariable(String normalizedName, double value, MolangContext context) {
        String key = "variable." + normalizedName;
        if (MolangParser.VARIABLES.containsKey(key)) {
            MolangParser.INSTANCE.setValue(key, () -> value);
            return;
        }
        String alias = "v." + normalizedName;
        if (MolangParser.VARIABLES.containsKey(alias)) {
            MolangParser.INSTANCE.setValue(alias, () -> value);
        }
    }

    private static LazyVariable findExisting(String primary, String alias) {
        LazyVariable var = MolangParser.VARIABLES.get(primary);
        return var != null ? var : MolangParser.VARIABLES.get(alias);
    }
}
