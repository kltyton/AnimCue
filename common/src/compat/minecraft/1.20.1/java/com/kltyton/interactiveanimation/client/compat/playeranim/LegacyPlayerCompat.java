package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.platform.PlatformMods;

/** Classloading-safe probe and initializer for 1.20.1 PlayerAnimator, bendy-lib, and PAL More Rotation. */
public final class LegacyPlayerCompat {
    private LegacyPlayerCompat() {}

    public static boolean hasPlayerAnimator() {
        return PlatformMods.isLoaded("player-animator") || PlatformMods.isLoaded("playeranimator");
    }

    public static boolean hasBendyLib() {
        return PlatformMods.isLoaded("bendy-lib") || PlatformMods.isLoaded("bendylib");
    }

    public static boolean hasMoreRotation() {
        return PlatformMods.isLoaded("playeranimationlibrarymorerotation");
    }

    public static void initialize() {
        if (hasPlayerAnimator()) {
            PlayerAnimatorScenes.initialize();
        }
    }
}
