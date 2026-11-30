package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;

/**
 * Classloading-safe entry point for optional Player Animation Library (PAL 1.2.x + extensions) MoLang soft bridge on modern targets (26.1.2 / 26.2).
 * Never loads client-only PAL or Redlance Mocha classes on dedicated servers.
 */
public final class PalMolangBridge implements MolangRegistry.MolangBridge {
    private PalMolangBridge() {}

    public static void install() {
        MolangRegistry.registerBridge(new PalMolangBridge());
    }

    @Override
    public String modId() {
        return "player_animation_library";
    }

    @Override
    public int priority() {
        return 50;
    }

    @Override
    public double resolveQuery(String normalizedName, double[] args, MolangContext context) {
        if (context == null || context.entity() == null || context.level() == null || !context.level().isClientSide()) {
            return Double.NaN;
        }
        return PalClientMolangBridge.resolveQuery(normalizedName, context);
    }
}
