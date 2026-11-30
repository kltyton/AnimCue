package yesman.epicfight.world.capabilities.entitypatch.player;

import net.minecraft.world.entity.player.Player;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

public abstract class PlayerPatch<T extends Player> extends LivingEntityPatch<T> {
    public abstract boolean isEpicFightMode();
}
