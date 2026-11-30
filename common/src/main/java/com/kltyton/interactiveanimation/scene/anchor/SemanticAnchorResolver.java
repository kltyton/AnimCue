package com.kltyton.interactiveanimation.scene.anchor;

import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import com.kltyton.interactiveanimation.scene.terrain.TerrainSensor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Deterministic Tier-2 / Tier-3 dynamic anchor resolver shared by server and client. */
public final class SemanticAnchorResolver {
    private static final double REFERENCE_HUMANOID_HEIGHT = 1.8;
    private static final double PIXELS_PER_BLOCK = 16.0;

    private SemanticAnchorResolver() {}

    public static TargetAnchor.TargetMetrics metricsOf(Entity entity) {
        if (entity == null) return TargetAnchor.TargetMetrics.UNIT;
        double width = Math.max(0.1, entity.getBbWidth());
        double height = Math.max(0.1, entity.getBbHeight());
        double eyeHeight = Math.max(0.05, entity.getEyeHeight());
        float entityScale = EntityMetricsCompat.entityScale(entity);
        double heightRatio = height / REFERENCE_HUMANOID_HEIGHT;
        double scaleRatio = Math.max(0.35, Math.min(3.0, heightRatio > 0 ? heightRatio : entityScale));
        return new TargetAnchor.TargetMetrics(width, height, eyeHeight, scaleRatio, Math.min(0.25, width * 0.12));
    }

    public static TargetAnchor.Transform resolve(Entity target, TargetAnchor.SemanticPoint point) {
        if (target == null || point == null) return null;
        float yaw = target instanceof LivingEntity living ? living.yBodyRot : target.getYRot();
        return resolveGeometric(target.position(), yaw, metricsOf(target), target.getType(),
                TargetAnchor.Spec.semantic("_inline", "_inline", point), 0.6);
    }

    public static TargetAnchor.Transform resolve(Entity target, Entity requester, TargetAnchor.Spec spec) {
        if (spec == null) return null;
        if (spec.explicitPosition() != null) {
            float yaw = spec.explicitYaw() != null ? spec.explicitYaw() : 0.0F;
            return TargetAnchor.Transform.explicit(spec.explicitPosition(), yaw);
        }
        if (target == null) return null;
        if (spec.socket() != null && !spec.socket().isBlank()) {
            SceneSocket.Transform sock = SocketRegistry.resolveEntitySocket(target, spec.socket(), 1.0F);
            if (sock != null) {
                if (spec.boneOffset() != null && spec.boneOffset().lengthSqr() > 1e-10) {
                    sock = sock.composeLocal(spec.boneOffset().scale(1.0 / PIXELS_PER_BLOCK), Vec3.ZERO);
                }
                return sock.toAnchorTransform(metricsOf(target), TargetAnchor.ResolutionTier.SEMANTIC_BODY);
            }
        }
        float yaw = target instanceof LivingEntity living ? living.yBodyRot : target.getYRot();
        double requesterWidth = requester == null ? 0.6 : Math.max(0.1, requester.getBbWidth());
        TargetAnchor.Transform resolved = resolveGeometric(target.position(), yaw, metricsOf(target), target.getType(), spec, requesterWidth);
        if (spec.groundSnap() && target.level() != null && resolved != null) {
            double snappedY = TerrainSensor.sampleGroundY(target.level(), resolved.position().x, resolved.position().y,
                    resolved.position().z, 1.25, 2.0);
            if (!Double.isNaN(snappedY)) {
                resolved = new TargetAnchor.Transform(
                        new Vec3(resolved.position().x, snappedY, resolved.position().z),
                        resolved.orientation(), resolved.yaw(), resolved.surfaceNormal(),
                        resolved.metrics(), resolved.tier());
            }
        }
        return resolved;
    }

    /** Pure geometric resolution without requiring a live MC world (used on both runtime & unit tests). */
    public static TargetAnchor.Transform resolveGeometric(Vec3 basePosition, float targetYaw,
                                                          TargetAnchor.TargetMetrics metrics,
                                                          EntityType<?> entityType,
                                                          TargetAnchor.Spec spec,
                                                          double requesterWidth) {
        if (spec.explicitPosition() != null) {
            float yaw = spec.explicitYaw() != null ? spec.explicitYaw() : targetYaw;
            return TargetAnchor.Transform.explicit(spec.explicitPosition(), yaw);
        }
        TargetAnchor.SemanticPoint point = spec.semantic() != null
                ? spec.semantic()
                : (spec.fallback() != null ? spec.fallback() : TargetAnchor.SemanticPoint.CHEST);
        TargetAnchorRegistry.Proportion prop = TargetAnchorRegistry.proportion(entityType, point);

        double localY = point == TargetAnchor.SemanticPoint.EYE
                ? metrics.eyeHeight()
                : prop.localRatio().y * metrics.height();
        Vec3 localPoint = new Vec3(
                prop.localRatio().x * metrics.width(),
                localY,
                prop.localRatio().z * metrics.width()
        );

        var frame = new SceneSubject.Frame(basePosition, targetYaw);
        Vec3 worldNormal = frame.offset(prop.localNormal());
        if (worldNormal.lengthSqr() > 1e-8) worldNormal = worldNormal.normalize();
        else worldNormal = frame.offset(new Vec3(0.0, 0.0, 1.0)).normalize();

        Vec3 worldPos;
        float resolvedYaw;
        if (spec.clearance()) {
            // Stand clear of target's AABB along the outward normal, facing directly back at the target.
            Vec3 horizNormal = new Vec3(worldNormal.x, 0.0, worldNormal.z);
            if (horizNormal.lengthSqr() < 1e-8) {
                horizNormal = frame.offset(new Vec3(0.0, 0.0, 1.0));
                horizNormal = new Vec3(horizNormal.x, 0.0, horizNormal.z);
            }
            horizNormal = horizNormal.normalize();
            double standDist = metrics.standClearance(requesterWidth, spec.margin());
            double y = spec.groundSnap() ? basePosition.y : basePosition.y + localPoint.y;
            worldPos = new Vec3(
                    basePosition.x + horizNormal.x * standDist,
                    y,
                    basePosition.z + horizNormal.z * standDist
            );
            // Face opposite to outward normal (i.e. looking toward target center).
            Vec3 lookDir = horizNormal.scale(-1.0);
            resolvedYaw = (float) Math.toDegrees(Math.atan2(-lookDir.x, lookDir.z));
        } else {
            worldPos = basePosition.add(frame.offset(localPoint));
            resolvedYaw = targetYaw;
        }

        if (spec.boneOffset() != null && spec.boneOffset().lengthSqr() > 1e-10) {
            Vec3 scaledOffset = spec.boneOffset().scale(1.0 / PIXELS_PER_BLOCK);
            worldPos = worldPos.add(frame.offset(scaledOffset));
        }

        if (spec.groundSnap() && !spec.clearance()) {
            worldPos = new Vec3(worldPos.x, basePosition.y, worldPos.z);
        }

        Quaternionf orientation = new Quaternionf().rotationY((float) Math.toRadians(-resolvedYaw));
        return new TargetAnchor.Transform(worldPos, orientation, resolvedYaw, worldNormal,
                metrics, TargetAnchor.ResolutionTier.SEMANTIC_BODY);
    }
}
