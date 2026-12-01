package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** MC 26.3+ entity state accessor adapter. */
public final class EntityStateCompat {
    private EntityStateCompat() {}

    public static boolean isSwinging(LivingEntity living) {
        return living != null && living.isSwinging();
    }

    public static int invulnerableTime(Entity entity) {
        return entity != null ? entity.getInvulnerableTime() : 0;
    }
}
