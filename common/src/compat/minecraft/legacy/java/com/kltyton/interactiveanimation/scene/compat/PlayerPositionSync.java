package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;

public final class PlayerPositionSync {
    private PlayerPositionSync() {}

    public static void confirm(ServerPlayer player) {
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), 0, 0, RelativeMovement.ROTATION);
    }
}
