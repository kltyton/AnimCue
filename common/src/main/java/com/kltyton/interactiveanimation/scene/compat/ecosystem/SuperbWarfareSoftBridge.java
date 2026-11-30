package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector4d;

/** Zero-reflection optional soft bridge for Superb Warfare vehicles (moving frame & native seat sockets). */
final class SuperbWarfareSoftBridge {
    private SuperbWarfareSoftBridge() {}

    static void install() {
        WorldFrameRegistry.register(new WorldFrameRegistry.Provider() {
            @Override
            public String modId() {
                return "superbwarfare";
            }

            @Override
            public WorldFrameRegistry.ReferenceFrame resolveFrame(Level level, Entity entity, Vec3 worldPos) {
                try {
                    Entity baseEntity = resolveVehicleEntity(entity);
                    if (!(baseEntity instanceof VehicleEntity vehicle)) return null;
                    float yaw = baseEntity.getYRot();
                    Quaternionf orientation = sampleVehicleOrientation(vehicle, yaw);
                    return new WorldFrameRegistry.ReferenceFrame(
                            "sbw_vehicle_" + baseEntity.getId(),
                            baseEntity.position(),
                            orientation,
                            baseEntity.getDeltaMovement(),
                            "superbwarfare");
                } catch (LinkageError | RuntimeException ignored) {
                    return null;
                }
            }
        });

        SocketRegistry.registerGlobalEntity((entity, socketId, partialTick) -> {
            try {
                if (!(entity instanceof VehicleEntity vehicle)) return null;
                if (!socketId.startsWith("seat_")) return null;
                int seatIdx = Integer.parseInt(socketId.substring("seat_".length()));
                if (seatIdx < 0) return null;
                SeatInfo seat = vehicle.getSeat(seatIdx);
                if (seat == null) return null;
                Vec3 localPos = seat.getPosition();
                if (localPos == null) return null;
                Matrix4d mat = vehicle.getTransformFromString(seat.transform, partialTick);
                if (mat == null) mat = vehicle.getTransformFromString(seat.transform);
                if (mat == null) return null;
                Vector4d pt = vehicle.transformPosition(mat, localPos.x, localPos.y, localPos.z);
                if (pt == null) return null;
                Vec3 seatWorld = new Vec3(pt.x, pt.y, pt.z);
                float seatYaw = entity.getYRot() + seat.getOrientation();
                Quaternionf rot = new Quaternionf().rotationY((float) Math.toRadians(-seatYaw));
                Vec3 fwd = new Vec3(-Math.sin(Math.toRadians(seatYaw)), 0.0, Math.cos(Math.toRadians(seatYaw)));
                return new SceneSocket.Transform(seatWorld, rot, fwd);
            } catch (LinkageError | RuntimeException ignored) {
                return null;
            }
        });
    }

    private static Entity resolveVehicleEntity(Entity entity) {
        if (entity instanceof VehicleEntity) return entity;
        if (entity != null) {
            Entity vehicle = entity.getVehicle();
            if (vehicle instanceof VehicleEntity) return vehicle;
        }
        return null;
    }

    private static Quaternionf sampleVehicleOrientation(VehicleEntity vehicle, float fallbackYawDeg) {
        Matrix4d mat = vehicle.getVehicleTransform(1.0F);
        if (mat == null) {
            return new Quaternionf().rotationY((float) Math.toRadians(-fallbackYawDeg));
        }
        Vector4d o = vehicle.transformPosition(mat, 0.0, 0.0, 0.0);
        Vector4d px = vehicle.transformPosition(mat, 1.0, 0.0, 0.0);
        Vector4d py = vehicle.transformPosition(mat, 0.0, 1.0, 0.0);
        Vector4d pz = vehicle.transformPosition(mat, 0.0, 0.0, 1.0);
        if (o == null || px == null || py == null || pz == null) {
            return new Quaternionf().rotationY((float) Math.toRadians(-fallbackYawDeg));
        }
        return WorldFrameRegistry.ReferenceFrame.quaternionFromBasis(
                new Vec3(px.x - o.x, px.y - o.y, px.z - o.z),
                new Vec3(py.x - o.x, py.y - o.y, py.z - o.z),
                new Vec3(pz.x - o.x, pz.y - o.y, pz.z - o.z),
                fallbackYawDeg);
    }
}
