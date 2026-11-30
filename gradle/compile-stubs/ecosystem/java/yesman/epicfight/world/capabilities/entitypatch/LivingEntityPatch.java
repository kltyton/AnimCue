package yesman.epicfight.world.capabilities.entitypatch;

import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.types.EntityState;

public abstract class LivingEntityPatch<T extends LivingEntity> extends HurtableEntityPatch<T> {
    public abstract EntityState getEntityState();

    public abstract boolean isStunned();
}
