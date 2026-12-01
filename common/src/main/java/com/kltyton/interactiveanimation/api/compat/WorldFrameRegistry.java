package com.kltyton.interactiveanimation.api.compat;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Zero-reflection SPI for dynamic moving coordinate reference frames
 * (such as Valkyrien Skies 2 ships, Create contraptions, or custom moving platforms).
 */
public final class WorldFrameRegistry {
    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();

    private WorldFrameRegistry() {}

    public record ReferenceFrame(String id, Vec3 origin, Quaternionf orientation,
                                 Vec3 linearVelocity, Vec3 angularVelocityRadPerSec, String sourceMod) {
        public static final ReferenceFrame WORLD = new ReferenceFrame(
                "world", Vec3.ZERO, new Quaternionf(), Vec3.ZERO, Vec3.ZERO, "minecraft");

        public ReferenceFrame(String id, Vec3 origin, Quaternionf orientation,
                              Vec3 linearVelocity, String sourceMod) {
            this(id, origin, orientation, linearVelocity, Vec3.ZERO, sourceMod);
        }

        public ReferenceFrame {
            id = id == null ? "frame" : id;
            Objects.requireNonNull(origin, "origin");
            orientation = orientation == null ? new Quaternionf() : new Quaternionf(orientation);
            linearVelocity = linearVelocity == null ? Vec3.ZERO : linearVelocity;
            angularVelocityRadPerSec = angularVelocityRadPerSec == null ? Vec3.ZERO : angularVelocityRadPerSec;
            sourceMod = sourceMod == null ? "" : sourceMod;
        }

        public Quaternionf orientation() {
            return new Quaternionf(orientation);
        }

        public Vec3 toWorld(Vec3 localPos) {
            Vector3f v = new Vector3f((float) localPos.x, (float) localPos.y, (float) localPos.z);
            orientation.transform(v);
            return origin.add(v.x, v.y, v.z);
        }

        public Vec3 toLocal(Vec3 worldPos) {
            Vec3 rel = worldPos.subtract(origin);
            Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
            new Quaternionf(orientation).invert().transform(v);
            return new Vec3(v.x, v.y, v.z);
        }

        public Vec3 toWorldDirection(Vec3 localDir) {
            Vector3f v = new Vector3f((float) localDir.x, (float) localDir.y, (float) localDir.z);
            orientation.transform(v);
            return new Vec3(v.x, v.y, v.z);
        }

        public Vec3 toLocalDirection(Vec3 worldDir) {
            Vector3f v = new Vector3f((float) worldDir.x, (float) worldDir.y, (float) worldDir.z);
            new Quaternionf(orientation).invert().transform(v);
            return new Vec3(v.x, v.y, v.z);
        }

        /** Extrapolates this moving reference frame forward by {@code dtSeconds} using linear & angular velocity. */
        public ReferenceFrame extrapolate(double dtSeconds) {
            if (!Double.isFinite(dtSeconds) || Math.abs(dtSeconds) < 1.0e-7) return this;
            Vec3 nextOrigin = origin.add(linearVelocity.scale(dtSeconds));
            Quaternionf nextOrient = new Quaternionf(orientation);
            double angSpeed = angularVelocityRadPerSec.length();
            if (angSpeed > 1.0e-6) {
                double angle = angSpeed * dtSeconds;
                Vec3 axis = angularVelocityRadPerSec.scale(1.0 / angSpeed);
                Quaternionf deltaQ = new Quaternionf().fromAxisAngleRad(
                        (float) axis.x, (float) axis.y, (float) axis.z, (float) angle);
                nextOrient = deltaQ.mul(nextOrient).normalize();
            }
            return new ReferenceFrame(id, nextOrigin, nextOrient, linearVelocity, angularVelocityRadPerSec, sourceMod);
        }

        public float frameYawDegrees() {
            Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F);
            orientation.transform(fwd);
            return (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        }

        public float framePitchDegrees() {
            Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F);
            orientation.transform(fwd);
            double horiz = Math.hypot(fwd.x, fwd.z);
            return (float) Math.toDegrees(Math.atan2(-fwd.y, Math.max(1.0e-6, horiz)));
        }

        public float frameRollDegrees() {
            Vector3f right = new Vector3f(1.0F, 0.0F, 0.0F);
            orientation.transform(right);
            double horiz = Math.hypot(right.x, right.z);
            return (float) Math.toDegrees(Math.atan2(right.y, Math.max(1.0e-6, horiz)));
        }

        public float toWorldYaw(float localYaw) {
            return localYaw + frameYawDegrees();
        }

        public float toLocalYaw(float worldYaw) {
            return worldYaw - frameYawDegrees();
        }

        /**
         * Builds a unit 3D orientation quaternion from transformed local X/Y/Z basis axes,
         * falling back to horizontal yaw if the basis is degenerate or left-handed.
         */
        public static Quaternionf quaternionFromBasis(Vec3 ex, Vec3 ey, Vec3 ez, float fallbackYawDeg) {
            if (ex != null && ey != null && ez != null
                    && ex.lengthSqr() > 1.0e-6 && ey.lengthSqr() > 1.0e-6 && ez.lengthSqr() > 1.0e-6) {
                Vec3 x = ex.normalize();
                Vec3 yRaw = ey.subtract(x.scale(ey.dot(x)));
                if (yRaw.lengthSqr() > 1.0e-6) {
                    Vec3 y = yRaw.normalize();
                    Vec3 zNorm = ez.normalize();
                    if (x.cross(y).dot(zNorm) > 0.5) {
                        Vec3 z = x.cross(y).normalize();
                        Matrix3f basis = new Matrix3f(
                                (float) x.x, (float) x.y, (float) x.z,
                                (float) y.x, (float) y.y, (float) y.z,
                                (float) z.x, (float) z.y, (float) z.z);
                        return new Quaternionf().setFromNormalized(basis).normalize();
                    }
                }
            }
            return new Quaternionf().rotationY((float) Math.toRadians(-fallbackYawDeg));
        }
    }

    public interface Provider {
        String modId();

        /**
         * Resolves a dynamic moving coordinate frame for the entity/position, or {@code null} if in normal world space.
         */
        ReferenceFrame resolveFrame(Level level, Entity entity, Vec3 worldPos);
    }

    public static void register(Provider provider) {
        Objects.requireNonNull(provider, "provider");
        if (PROVIDERS.stream().noneMatch(p -> p.modId().equals(provider.modId()))) {
            PROVIDERS.add(provider);
        }
    }

    public static List<Provider> providers() {
        return List.copyOf(PROVIDERS);
    }

    public static ReferenceFrame resolve(Level level, Entity entity, Vec3 worldPos) {
        if (PROVIDERS.isEmpty()) return null;
        Vec3 pos = worldPos != null ? worldPos : (entity != null ? entity.position() : Vec3.ZERO);
        for (Provider p : PROVIDERS) {
            ReferenceFrame frame = p.resolveFrame(level, entity, pos);
            if (frame != null) return frame;
        }
        return null;
    }
}
