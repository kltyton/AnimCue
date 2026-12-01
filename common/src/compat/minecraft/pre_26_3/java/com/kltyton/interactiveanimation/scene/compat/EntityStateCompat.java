package com.kltyton.interactiveanimation.scene.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** MC 1.20.1–26.2 entity field access adapter (replaced by public getters in MC 26.3+). */
public final class EntityStateCompat {
    private EntityStateCompat() {}

    public static boolean isSwinging(LivingEntity living) {
        return living != null && living.swinging;
    }

    public static int invulnerableTime(Entity entity) {
        return entity != null ? entity.invulnerableTime : 0;
    }
}
