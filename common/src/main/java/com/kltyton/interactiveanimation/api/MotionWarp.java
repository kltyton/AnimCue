package com.kltyton.interactiveanimation.api;

import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.phys.Vec3;

/** Motion Warping window specifications and runtime warp targets. */
public final class MotionWarp {
    private MotionWarp() {}

    public enum Mode {
        /** Distributes residual translation & yaw delta across the window (arc-length weighted or eased). */
        SKEW_ADDITIVE,
        /** Scales the authored root displacement vector proportionally to match target distance. */
        SCALE_ROOT_MOTION,
        /** Eliminates start-of-scene teleport, blends distance scaling + arc-length skew toward live target. */
        HYBRID_APPROACH;

        public static Mode parse(String name) {
            if (name == null || name.isBlank()) return HYBRID_APPROACH;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum AxisMask {
        XYZ(true, true, true),
        XZ(true, false, true),
        Y(false, true, false);

        private final boolean x;
        private final boolean y;
        private final boolean z;

        AxisMask(boolean x, boolean y, boolean z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public boolean x() { return x; }
        public boolean y() { return y; }
        public boolean z() { return z; }

        public Vec3 filter(Vec3 delta) {
            return new Vec3(x ? delta.x : 0.0, y ? delta.y : 0.0, z ? delta.z : 0.0);
        }

        public static AxisMask parse(String name) {
            if (name == null || name.isBlank()) return XYZ;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum CollisionPolicy {
        IGNORE,
        SLIDE,
        ABORT_BLOCKED;

        public static CollisionPolicy parse(String name) {
            if (name == null || name.isBlank()) return SLIDE;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Window(String id, double startSeconds, double endSeconds, String targetAnchor,
                         Mode mode, AxisMask axes, boolean warpYaw, boolean arcLengthWeighted,
                         double maxDistance, double maxStepPerTick, double minScale, double maxScale,
                         CollisionPolicy collisionPolicy, SceneBlend.Curve easing) {
        public static final double DEFAULT_MAX_DISTANCE = 6.0;
        public static final double DEFAULT_MAX_STEP = 1.5;
        public static final double DEFAULT_MIN_SCALE = 0.35;
        public static final double DEFAULT_MAX_SCALE = 2.5;

        public Window {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Warp window id must not be blank");
            if (!Double.isFinite(startSeconds) || !Double.isFinite(endSeconds) || startSeconds < 0.0 || endSeconds <= startSeconds) {
                throw new IllegalArgumentException("Invalid warp window range [" + startSeconds + ", " + endSeconds + "]");
            }
            if (targetAnchor == null || targetAnchor.isBlank()) {
                throw new IllegalArgumentException("Warp window target anchor must not be blank");
            }
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(axes, "axes");
            Objects.requireNonNull(collisionPolicy, "collisionPolicy");
            Objects.requireNonNull(easing, "easing");
            if (!Double.isFinite(maxDistance) || maxDistance <= 0.0) throw new IllegalArgumentException("Invalid maxDistance");
            if (!Double.isFinite(maxStepPerTick) || maxStepPerTick <= 0.0) throw new IllegalArgumentException("Invalid maxStepPerTick");
            if (!Double.isFinite(minScale) || !Double.isFinite(maxScale) || minScale <= 0.0 || maxScale < minScale) {
                throw new IllegalArgumentException("Invalid scale bounds");
            }
        }

        public static Window hybridApproach(String id, double startSeconds, double endSeconds,
                                            String targetAnchor, AxisMask axes, boolean warpYaw) {
            return new Window(id, startSeconds, endSeconds, targetAnchor, Mode.HYBRID_APPROACH, axes, warpYaw,
                    true, DEFAULT_MAX_DISTANCE, DEFAULT_MAX_STEP, DEFAULT_MIN_SCALE, DEFAULT_MAX_SCALE,
                    CollisionPolicy.SLIDE, SceneBlend.Curve.SMOOTHSTEP);
        }

        public static Window skew(String id, double startSeconds, double endSeconds,
                                  String targetAnchor, AxisMask axes, boolean warpYaw) {
            return new Window(id, startSeconds, endSeconds, targetAnchor, Mode.SKEW_ADDITIVE, axes, warpYaw,
                    true, DEFAULT_MAX_DISTANCE, DEFAULT_MAX_STEP, DEFAULT_MIN_SCALE, DEFAULT_MAX_SCALE,
                    CollisionPolicy.SLIDE, SceneBlend.Curve.SMOOTHSTEP);
        }

        public static Window scale(String id, double startSeconds, double endSeconds,
                                   String targetAnchor, AxisMask axes, boolean warpYaw) {
            return new Window(id, startSeconds, endSeconds, targetAnchor, Mode.SCALE_ROOT_MOTION, axes, warpYaw,
                    false, DEFAULT_MAX_DISTANCE, DEFAULT_MAX_STEP, DEFAULT_MIN_SCALE, DEFAULT_MAX_SCALE,
                    CollisionPolicy.SLIDE, SceneBlend.Curve.SMOOTHSTEP);
        }
    }

    public record Target(Vec3 position, float yaw, boolean hasYaw, double clearanceRadius) {
        public Target {
            Objects.requireNonNull(position, "position");
            if (!Double.isFinite(clearanceRadius) || clearanceRadius < 0.0) {
                throw new IllegalArgumentException("Invalid clearanceRadius");
            }
        }

        public static Target at(Vec3 position) {
            return new Target(position, 0.0F, false, 0.0);
        }

        public static Target at(Vec3 position, float yaw) {
            return new Target(position, yaw, true, 0.0);
        }

        public static Target fromAnchor(TargetAnchor.Transform transform) {
            Objects.requireNonNull(transform, "transform");
            return new Target(transform.position(), transform.yaw(), true, transform.metrics().width() * 0.5);
        }
    }
}
