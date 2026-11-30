package com.kltyton.interactiveanimation.api;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 6DoF named attachment & contact sockets for entities, weapons/items, vehicles, and blocks.
 * Bridges both Socket -> IK (hands grabbing weapon foregrip / vehicle door handle / lever)
 * and Socket -> Prop/Actor attachment (items or actors following a socket transform).
 */
public final class SceneSocket {
    private SceneSocket() {}

    public record Transform(Vec3 position, Quaternionf orientation, Vec3 normal) {
        public Transform {
            Objects.requireNonNull(position, "position");
            orientation = orientation == null ? new Quaternionf() : new Quaternionf(orientation);
            normal = normal == null || normal.lengthSqr() < 1e-8 ? new Vec3(0.0, 0.0, 1.0) : normal.normalize();
        }

        public Quaternionf orientation() {
            return new Quaternionf(orientation);
        }

        /** Composes a local-space offset (blocks) and Euler rotation (degrees) onto this 6DoF transform. */
        public Transform composeLocal(Vec3 localOffsetBlocks, Vec3 localEulerDeg) {
            Quaternionf q = new Quaternionf(orientation);
            Vec3 worldPos = position;
            if (localOffsetBlocks != null && localOffsetBlocks.lengthSqr() > 1e-10) {
                Vector3f v = new Vector3f((float) localOffsetBlocks.x, (float) localOffsetBlocks.y, (float) localOffsetBlocks.z);
                q.transform(v);
                worldPos = position.add(v.x, v.y, v.z);
            }
            if (localEulerDeg != null && localEulerDeg.lengthSqr() > 1e-10) {
                q.rotateZYX(
                        (float) Math.toRadians(localEulerDeg.z),
                        (float) Math.toRadians(localEulerDeg.y),
                        (float) Math.toRadians(localEulerDeg.x));
            }
            Vector3f n = new Vector3f(0.0F, 0.0F, 1.0F);
            q.transform(n);
            return new Transform(worldPos, q, new Vec3(n.x, n.y, n.z));
        }

        public Transform lerp(Transform other, double alpha) {
            double t = Math.max(0.0, Math.min(1.0, alpha));
            Vec3 pos = position.lerp(other.position, t);
            Quaternionf rot = new Quaternionf(orientation).slerp(other.orientation, (float) t);
            Vec3 norm = normal.lerp(other.normal, t);
            return new Transform(pos, rot, norm);
        }

        public TargetAnchor.Transform toAnchorTransform(TargetAnchor.TargetMetrics metrics, TargetAnchor.ResolutionTier tier) {
            Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F);
            orientation.transform(fwd);
            float yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
            return new TargetAnchor.Transform(position, orientation, yaw, normal, metrics, tier);
        }
    }

    /** Declarative socket definition attached to a role/bone inside a scene JSON. */
    public record Spec(String id, String role, String bone, Vec3 localOffsetPx, Vec3 localRotationDeg) {
        public Spec {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Socket id must not be blank");
            if (role == null || role.isBlank()) throw new IllegalArgumentException("Socket role must not be blank");
            localOffsetPx = localOffsetPx == null ? Vec3.ZERO : localOffsetPx;
            localRotationDeg = localRotationDeg == null ? Vec3.ZERO : localRotationDeg;
        }
    }

    @FunctionalInterface
    public interface EntityProvider {
        Transform resolve(Entity entity, String socketId, float partialTick);
    }

    @FunctionalInterface
    public interface ItemProvider {
        Transform resolve(Entity holder, ItemStack stack, String socketId, Transform handBase, float partialTick);
    }

    @FunctionalInterface
    public interface BlockProvider {
        Transform resolve(Level level, BlockPos pos, BlockState state, String socketId);
    }
}
