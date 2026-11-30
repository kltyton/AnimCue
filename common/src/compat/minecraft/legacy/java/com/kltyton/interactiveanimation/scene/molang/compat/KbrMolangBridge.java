package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;

/**
 * Classloading-safe entry point for optional Kltyton Bedrock Runtime (KBR) MoLang soft integration on legacy targets (1.20.1 / 1.21.1).
 * Never loads client-only KBR classes on dedicated servers.
 */
public final class KbrMolangBridge implements MolangRegistry.MolangBridge {
    private KbrMolangBridge() {}

    public static void install() {
        MolangRegistry.registerBridge(new KbrMolangBridge());
    }

    @Override
    public String modId() {
        return "kltyton_bedrock_runtime";
    }

    @Override
    public int priority() {
        return 60;
    }

    @Override
    public double resolveQuery(String normalizedName, double[] args, MolangContext context) {
        if (context == null || context.level() == null || !context.level().isClientSide()) return Double.NaN;
        return KbrClientMolangBridge.resolveQuery(normalizedName, context);
    }

    @Override
    public double readVariable(String normalizedName, MolangContext context) {
        if (context == null || context.entity() == null || context.level() == null || !context.level().isClientSide()) {
            return Double.NaN;
        }
        return KbrClientMolangBridge.readVariable(normalizedName, context);
    }

    @Override
    public void writeVariable(String normalizedName, double value, MolangContext context) {
        if (context == null || context.entity() == null || context.level() == null || !context.level().isClientSide()) {
            return;
        }
        KbrClientMolangBridge.writeVariable(normalizedName, value, context);
    }
}
