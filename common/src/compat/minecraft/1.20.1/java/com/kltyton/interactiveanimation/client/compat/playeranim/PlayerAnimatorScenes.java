package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.render.PlayerPoseOwnership;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;

final class PlayerAnimatorScenes {
    private PlayerAnimatorScenes() {}

    static void initialize() {
        PlayerAnimationAccess.REGISTER_ANIMATION_EVENT.register((player, stack) -> {
            PlayerPoseOwnership.register(player);
            stack.addAnimLayer(900, new PlayerAnimatorSceneLayer(player));
        });
    }
}
