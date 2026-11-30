package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.platform.PlatformMods;
import com.kltyton.interactiveanimation.scene.molang.compat.GeckoMolangBridge;
import com.kltyton.interactiveanimation.scene.molang.compat.KbrMolangBridge;
import com.kltyton.interactiveanimation.scene.molang.compat.PalMolangBridge;
import com.kltyton.interactiveanimation.scene.molang.compat.SbmMolangBridge;
import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;

/**
 * Isolated mod-loaded bootstrap for all optional P2 combat, vehicle, and physics mod soft bridges.
 * Never loads any third-party class unless the corresponding mod ID is actually present.
 */
public final class EcosystemCompatBootstrap {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private EcosystemCompatBootstrap() {}

    public static void initialize() {
        if (!INITIALIZED.compareAndSet(false, true)) return;
        installIfLoaded("epicfight", EpicFightSoftBridge::install);
        installIfLoaded("bettercombat", BetterCombatSoftBridge::install);
        installIfLoaded("tacz", TaczSoftBridge::install);
        installIfLoaded("valkyrienskies", ValkyrienSkiesSoftBridge::install);
        installIfLoaded("create", CreateContraptionSoftBridge::install);
        installIfLoaded("superbwarfare", SuperbWarfareSoftBridge::install);
        installIfLoaded("geckolib", GeckoMolangBridge::install);
        installIfLoaded("kltyton_bedrock_runtime", KbrMolangBridge::install);
        installIfLoaded("player_animation_library", PalMolangBridge::install);
        installIfLoaded("simplebedrockmodel", SbmMolangBridge::install);
    }

    private static void installIfLoaded(String modId, Runnable installer) {
        if (!PlatformMods.isLoaded(modId)) return;
        try {
            installer.run();
            LOGGER.info("AnimCue enabled optional soft integration for {}", modId);
        } catch (LinkageError | RuntimeException error) {
            LOGGER.warn("AnimCue skipped optional integration for {} due to API mismatch: {}", modId, error.getMessage());
        }
    }
}
