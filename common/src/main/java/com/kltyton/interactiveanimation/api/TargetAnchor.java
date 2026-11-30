package com.kltyton.interactiveanimation.api;

import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Dynamic target anchor specification and resolved world transform for Motion Warping & IK. */
public final class TargetAnchor {
    private TargetAnchor() {}

    public enum SemanticPoint {
        FEET,
        WAIST,
        CHEST,
        FRONT_CHEST,
        BACK,
        NECK,
        HEAD,
        EYE,
        LEFT_SHOULDER,
        RIGHT_SHOULDER,
        LEFT_HAND,
        RIGHT_HAND,
        WEAPON_GRIP,
        WEAPON_TIP,
        MOUNT_SEAT;

        public static SemanticPoint parse(String name) {
            if (name == null || name.isBlank()) return CHEST;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum ResolutionTier {
        /** Exact live client-side model bone / locator world transform. */
        LIVE_BONE,
        /** Deterministic body-proportion / AABB surface calculation (identical on server & client). */
        SEMANTIC_BODY,
        /** Explicit world position or user-provided runtime transform. */
        EXPLICIT
    }

    public record TargetMetrics(double width, double height, double eyeHeight, double scaleRatio, double surfaceMargin) {
        public static final TargetMetrics UNIT = new TargetMetrics(0.6, 1.8, 1.62, 1.0, 0.08);

        public TargetMetrics {
            if (!Double.isFinite(width) || width < 0) throw new IllegalArgumentException("Invalid width");
            if (!Double.isFinite(height) || height < 0) throw new IllegalArgumentException("Invalid height");
            if (!Double.isFinite(eyeHeight) || eyeHeight < 0) throw new IllegalArgumentException("Invalid eyeHeight");
            if (!Double.isFinite(scaleRatio) || scaleRatio <= 0) throw new IllegalArgumentException("Invalid scaleRatio");
            if (!Double.isFinite(surfaceMargin) || surfaceMargin < 0) throw new IllegalArgumentException("Invalid surfaceMargin");
        }

        /** Safe non-clipping center-to-center stand distance between an actor and this target. */
        public double standClearance(double actorWidth, double extraMargin) {
            return Math.max(0.0, actorWidth * 0.5 + width * 0.5 + Math.max(0.0, extraMargin));
        }
    }

    public record Transform(Vec3 position, Quaternionf orientation, float yaw, Vec3 surfaceNormal,
                            TargetMetrics metrics, ResolutionTier tier) {
        public Transform {
            Objects.requireNonNull(position, "position");
            orientation = orientation == null ? new Quaternionf() : new Quaternionf(orientation);
            surfaceNormal = surfaceNormal == null || surfaceNormal.lengthSqr() < 1e-8
                    ? new Vec3(0, 0, 1) : surfaceNormal.normalize();
            metrics = metrics == null ? TargetMetrics.UNIT : metrics;
            Objects.requireNonNull(tier, "tier");
        }

        public Quaternionf orientation() {
            return new Quaternionf(orientation);
        }

        public static Transform explicit(Vec3 position, float yaw) {
            double rad = Math.toRadians(yaw);
            Vec3 normal = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
            return new Transform(position, new Quaternionf().rotationY((float) Math.toRadians(-yaw)),
                    yaw, normal, TargetMetrics.UNIT, ResolutionTier.EXPLICIT);
        }
    }

    /**
     * Declarative specification of a dynamic anchor.
     * Can bind to a role's live bone (with semantic fallback), a pure semantic body point, or an explicit world pose.
     */
    public record Spec(String id, String role, String bone, Vec3 boneOffset,
                       SemanticPoint semantic, SemanticPoint fallback,
                       boolean clearance, double margin, boolean groundSnap,
                       Vec3 explicitPosition, Float explicitYaw, String socket) {
        /** Backward-compatible 0.2.0 constructor. */
        public Spec(String id, String role, String bone, Vec3 boneOffset,
                    SemanticPoint semantic, SemanticPoint fallback,
                    boolean clearance, double margin, boolean groundSnap,
                    Vec3 explicitPosition, Float explicitYaw) {
            this(id, role, bone, boneOffset, semantic, fallback, clearance, margin, groundSnap,
                    explicitPosition, explicitYaw, null);
        }

        public Spec {
            Objects.requireNonNull(id, "id");
            if (id.isBlank()) throw new IllegalArgumentException("Anchor id must not be blank");
            boneOffset = boneOffset == null ? Vec3.ZERO : boneOffset;
            if (!Double.isFinite(margin) || margin < 0.0) throw new IllegalArgumentException("Invalid anchor margin");
        }

        public static Spec bone(String id, String role, String bone, Vec3 boneOffset, SemanticPoint fallback) {
            return new Spec(id, Objects.requireNonNull(role, "role"), Objects.requireNonNull(bone, "bone"),
                    boneOffset, null, fallback == null ? SemanticPoint.CHEST : fallback,
                    false, 0.0, false, null, null, null);
        }

        public static Spec socket(String id, String role, String socketId, Vec3 offsetPx, SemanticPoint fallback) {
            return new Spec(id, Objects.requireNonNull(role, "role"), null, offsetPx,
                    null, fallback == null ? SemanticPoint.CHEST : fallback,
                    false, 0.0, false, null, null, Objects.requireNonNull(socketId, "socketId"));
        }

        public static Spec semantic(String id, String role, SemanticPoint semantic) {
            return new Spec(id, Objects.requireNonNull(role, "role"), null, Vec3.ZERO,
                    Objects.requireNonNull(semantic, "semantic"), semantic,
                    false, 0.0, false, null, null, null);
        }

        public static Spec standInFront(String id, String role, double margin, boolean groundSnap) {
            return new Spec(id, Objects.requireNonNull(role, "role"), null, Vec3.ZERO,
                    SemanticPoint.FRONT_CHEST, SemanticPoint.FRONT_CHEST,
                    true, margin, groundSnap, null, null, null);
        }

        public static Spec world(String id, Vec3 position, Float yaw) {
            return new Spec(id, null, null, Vec3.ZERO, null, null, false, 0.0, false,
                    Objects.requireNonNull(position, "position"), yaw, null);
        }
    }

    public record Context(String anchorId, String requesterRole, Entity requesterEntity,
                          Entity targetEntity, double seconds) {}

    @FunctionalInterface
    public interface Provider {
        Transform resolve(Context context);
    }
}
