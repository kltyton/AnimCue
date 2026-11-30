package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Zero-reflection optional soft bridge for Create moving contraption frames and sockets. */
final class CreateContraptionSoftBridge {
    private static final Vec3 UNIT_X = new Vec3(1.0, 0.0, 0.0);
    private static final Vec3 UNIT_Y = new Vec3(0.0, 1.0, 0.0);
    private static final Vec3 UNIT_Z = new Vec3(0.0, 0.0, 1.0);

    private CreateContraptionSoftBridge() {}

    static void install() {
        WorldFrameRegistry.register(new WorldFrameRegistry.Provider() {
            @Override
            public String modId() {
                return "create";
            }

            @Override
            public WorldFrameRegistry.ReferenceFrame resolveFrame(Level level, Entity entity, Vec3 worldPos) {
                try {
                    Entity baseEntity = resolveContraptionEntity(entity);
                    if (!(baseEntity instanceof AbstractContraptionEntity contraption)) return null;
                    Vec3 origin = contraption.toGlobalVector(Vec3.ZERO, 1.0F);
                    if (origin == null) origin = baseEntity.position();
                    Quaternionf orientation = sampleOrientation(contraption, origin, 1.0F, baseEntity.getYRot());
                    return new WorldFrameRegistry.ReferenceFrame(
                            "create_contraption_" + baseEntity.getId(),
                            origin,
                            orientation,
                            baseEntity.getDeltaMovement(),
                            "create");
                } catch (LinkageError | RuntimeException ignored) {
                    return null;
                }
            }
        });

        SocketRegistry.registerGlobalEntity((entity, socketId, partialTick) -> {
            try {
                if (!(entity instanceof AbstractContraptionEntity contraption)) return null;
                if (!socketId.startsWith("contraption_")) return null;
                Vec3 origin = contraption.toGlobalVector(Vec3.ZERO, partialTick);
                if (origin == null) origin = entity.position();
                Quaternionf orientation = sampleOrientation(contraption, origin, partialTick, entity.getYRot());
                Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F);
                orientation.transform(fwd);
                return new SceneSocket.Transform(origin, orientation, new Vec3(fwd.x, fwd.y, fwd.z));
            } catch (LinkageError | RuntimeException ignored) {
                return null;
            }
        });
    }

    private static Entity resolveContraptionEntity(Entity entity) {
        if (entity instanceof AbstractContraptionEntity) return entity;
        if (entity != null) {
            Entity vehicle = entity.getVehicle();
            if (vehicle instanceof AbstractContraptionEntity) return vehicle;
        }
        return null;
    }

    private static Quaternionf sampleOrientation(AbstractContraptionEntity contraption, Vec3 origin,
                                                 float partialTick, float fallbackYawDeg) {
        Vec3 px = contraption.toGlobalVector(UNIT_X, partialTick);
        Vec3 py = contraption.toGlobalVector(UNIT_Y, partialTick);
        Vec3 pz = contraption.toGlobalVector(UNIT_Z, partialTick);
        if (px == null || py == null || pz == null) {
            return new Quaternionf().rotationY((float) Math.toRadians(-fallbackYawDeg));
        }
        return WorldFrameRegistry.ReferenceFrame.quaternionFromBasis(
                px.subtract(origin), py.subtract(origin), pz.subtract(origin), fallbackYawDeg);
    }
}
