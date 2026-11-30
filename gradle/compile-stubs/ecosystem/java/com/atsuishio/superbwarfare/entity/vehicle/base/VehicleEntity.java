package com.atsuishio.superbwarfare.entity.vehicle.base;

import com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.joml.Matrix4d;
import org.joml.Vector4d;

public abstract class VehicleEntity extends Entity {
    protected VehicleEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    public abstract int getMaxPassengers();

    public abstract SeatInfo getSeat(int index);

    public abstract Matrix4d getTransformFromString(String name);

    public abstract Matrix4d getTransformFromString(String name, float partialTick);

    public abstract Matrix4d getVehicleTransform(float partialTick);

    public abstract Vector4d transformPosition(Matrix4d transform, double x, double y, double z);
}
