package com.simibubi.create.content.contraptions;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public abstract class AbstractContraptionEntity extends Entity {
    protected AbstractContraptionEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    public abstract Vec3 toGlobalVector(Vec3 localVec, float partialTicks);
    public abstract Vec3 toLocalVector(Vec3 globalVec, float partialTicks);
}
