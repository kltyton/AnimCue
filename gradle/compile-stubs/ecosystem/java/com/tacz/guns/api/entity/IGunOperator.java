package com.tacz.guns.api.entity;

import net.minecraft.world.entity.LivingEntity;

public interface IGunOperator {
    static IGunOperator fromLivingEntity(LivingEntity entity) { return null; }
    boolean getSynIsAiming();
    void cancelReload();
}
