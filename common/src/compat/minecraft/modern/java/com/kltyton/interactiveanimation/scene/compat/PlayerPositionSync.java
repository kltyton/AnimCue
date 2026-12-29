package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;

public final class PlayerPositionSync {
    private PlayerPositionSync() {}

    public static void confirm(ServerPlayer player) {
        var position = new PositionMoveRotation(player.position(), player.getDeltaMovement(), 0, 0);
        player.connection.teleport(position, Relative.ROTATION);
    }
}
