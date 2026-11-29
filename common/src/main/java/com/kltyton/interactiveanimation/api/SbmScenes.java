package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.client.compat.sbm.SbmPoseSession;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.platform.PlatformMods;

/**
 * Classloading-safe SimpleBedrockModel (SBM v1 &amp; v2) helper API for downstream renderers.
 * Renders using {@code renderToBuffer} while an AnimCue entity render is active are composed automatically;
 * renderers on deferred pipelines can also compose and restore explicitly via {@link #apply(ClientActor, Object)}.
 */
public final class SbmScenes {
    private SbmScenes() {}

    /** Returns {@code true} when {@code simplebedrockmodel} is loaded in the current environment. */
    public static boolean available() {
        return PlatformMods.isLoaded("simplebedrockmodel");
    }

    /**
     * Composes {@code actor}'s active bone tracks onto an SBM v1 {@code BedrockModel} or v2 {@code BoneTreeInstance}
     * and returns a {@link Runnable} that restores the original bone state after drawing.
     * Safely returns a no-op runnable when SBM is absent or {@code model} is not a recognized SBM instance.
     */
    public static Runnable apply(ClientActor actor, Object model) {
        return SbmPoseSession.applyNow(actor, model);
    }
}
