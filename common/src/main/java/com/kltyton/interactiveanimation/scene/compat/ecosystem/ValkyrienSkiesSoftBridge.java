package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** Zero-reflection optional soft bridge for Valkyrien Skies 2 moving ship coordinate frames. */
final class ValkyrienSkiesSoftBridge {
    private ValkyrienSkiesSoftBridge() {}

    static void install() {
        WorldFrameRegistry.register(new WorldFrameRegistry.Provider() {
            @Override
            public String modId() {
                return "valkyrienskies";
            }

            @Override
            public WorldFrameRegistry.ReferenceFrame resolveFrame(Level level, Entity entity, Vec3 worldPos) {
                if (level == null || worldPos == null) return null;
                try {
                    Ship ship = resolveShip(level, entity, worldPos);
                    if (ship == null) return null;
                    ShipTransform tr = ship.getTransform();
                    if (tr == null) return null;
                    Vector3dc pos = tr.getPositionInWorld();
                    Quaterniondc rot = tr.getShipToWorldRotation();
                    Vector3dc vel = ship.getVelocity();
                    return new WorldFrameRegistry.ReferenceFrame(
                            "vs_ship_" + ship.getId(),
                            new Vec3(pos.x(), pos.y(), pos.z()),
                            new Quaternionf((float) rot.x(), (float) rot.y(), (float) rot.z(), (float) rot.w()),
                            vel == null ? Vec3.ZERO : new Vec3(vel.x(), vel.y(), vel.z()),
                            "valkyrienskies");
                } catch (LinkageError | RuntimeException ignored) {
                    return null;
                }
            }
        });
    }

    private static Ship resolveShip(Level level, Entity entity, Vec3 worldPos) {
        // 1. Direct shipyard-coordinate lookup (fast path when coordinates are in ship space).
        Ship direct = VSGameUtilsKt.getShipManagingPos(level, worldPos.x, worldPos.y, worldPos.z);
        if (direct != null) return direct;

        // 2. World-coordinate AABB intersection lookup (covers entities standing on or near a ship in world space).
        AABB probe = new AABB(
                worldPos.x - 0.5, worldPos.y - 1.0, worldPos.z - 0.5,
                worldPos.x + 0.5, worldPos.y + 0.5, worldPos.z + 0.5);
        Ship nearest = pickNearestShip(VSGameUtilsKt.getShipsIntersecting(level, probe), worldPos);
        if (nearest != null) return nearest;

        if (entity != null) {
            AABB entityBox = entity.getBoundingBox().inflate(0.5, 1.0, 0.5);
            return pickNearestShip(VSGameUtilsKt.getShipsIntersecting(level, entityBox), worldPos);
        }
        return null;
    }

    private static Ship pickNearestShip(Iterable<Ship> ships, Vec3 target) {
        if (ships == null) return null;
        Ship best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Ship candidate : ships) {
            if (candidate == null) continue;
            ShipTransform tr = candidate.getTransform();
            if (tr == null) continue;
            Vector3dc pos = tr.getPositionInWorld();
            if (pos == null) continue;
            double dx = pos.x() - target.x;
            double dy = pos.y() - target.y;
            double dz = pos.z() - target.z;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                best = candidate;
            }
        }
        return best;
    }
}
