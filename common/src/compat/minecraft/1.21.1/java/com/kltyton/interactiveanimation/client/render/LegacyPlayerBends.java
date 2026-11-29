package com.kltyton.interactiveanimation.client.render;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import net.minecraft.client.model.PlayerModel;

/** No-op on 1.21.1 where PAL handles player layers and multi-axis bends natively. */
public final class LegacyPlayerBends {
    private LegacyPlayerBends() {}

    public static void apply(ClientActor actor, PlayerModel<?> player, boolean nativeLayer) {}
}
