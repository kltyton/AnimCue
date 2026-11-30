package com.kltyton.interactiveanimation.scene.anchor;

import com.kltyton.interactiveanimation.api.TargetAnchor;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/** Registry for custom entity anatomy anchor profiles and bone alias overrides. */
public final class TargetAnchorRegistry {
    /** Normalized body proportion: x/z multiplied by width, y multiplied by height (in entity-local space, +Z forward, +X left). */
    public record Proportion(Vec3 localRatio, Vec3 localNormal) {
        public Proportion {
            Objects.requireNonNull(localRatio, "localRatio");
            localNormal = localNormal == null || localNormal.lengthSqr() < 1e-8
                    ? new Vec3(0.0, 0.0, 1.0) : localNormal.normalize();
        }
    }

    public record EntityProfile(Map<TargetAnchor.SemanticPoint, Proportion> points,
                                Map<String, String> boneAliases) {
        public EntityProfile {
            points = Map.copyOf(points == null ? Map.of() : points);
            boneAliases = Map.copyOf(boneAliases == null ? Map.of() : boneAliases);
        }
    }

    private static final Map<TargetAnchor.SemanticPoint, Proportion> DEFAULT_POINTS = createDefaults();
    private static final Map<EntityType<?>, EntityProfile> PROFILES = new HashMap<>();

    private TargetAnchorRegistry() {}

    private static Map<TargetAnchor.SemanticPoint, Proportion> createDefaults() {
        var map = new EnumMap<TargetAnchor.SemanticPoint, Proportion>(TargetAnchor.SemanticPoint.class);
        map.put(TargetAnchor.SemanticPoint.FEET, new Proportion(new Vec3(0.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.WAIST, new Proportion(new Vec3(0.0, 0.45, 0.0), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.CHEST, new Proportion(new Vec3(0.0, 0.68, 0.0), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.FRONT_CHEST, new Proportion(new Vec3(0.0, 0.68, 0.5), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.BACK, new Proportion(new Vec3(0.0, 0.68, -0.5), new Vec3(0.0, 0.0, -1.0)));
        map.put(TargetAnchor.SemanticPoint.NECK, new Proportion(new Vec3(0.0, 0.78, 0.15), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.HEAD, new Proportion(new Vec3(0.0, 0.88, 0.0), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.EYE, new Proportion(new Vec3(0.0, 0.90, 0.35), new Vec3(0.0, 0.0, 1.0)));
        // In MC entity local space (+Z forward), +X is entity's LEFT and -X is entity's RIGHT.
        map.put(TargetAnchor.SemanticPoint.LEFT_SHOULDER, new Proportion(new Vec3(0.45, 0.74, 0.25), new Vec3(0.5, 0.0, 0.866)));
        map.put(TargetAnchor.SemanticPoint.RIGHT_SHOULDER, new Proportion(new Vec3(-0.45, 0.74, 0.25), new Vec3(-0.5, 0.0, 0.866)));
        map.put(TargetAnchor.SemanticPoint.LEFT_HAND, new Proportion(new Vec3(0.55, 0.52, 0.35), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.RIGHT_HAND, new Proportion(new Vec3(-0.55, 0.52, 0.35), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.WEAPON_GRIP, new Proportion(new Vec3(-0.55, 0.52, 0.45), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.WEAPON_TIP, new Proportion(new Vec3(-0.55, 0.60, 1.15), new Vec3(0.0, 0.0, 1.0)));
        map.put(TargetAnchor.SemanticPoint.MOUNT_SEAT, new Proportion(new Vec3(0.0, 0.75, 0.0), new Vec3(0.0, 1.0, 0.0)));
        return Map.copyOf(map);
    }

    public static synchronized void register(EntityType<?> type, EntityProfile profile) {
        PROFILES.put(Objects.requireNonNull(type, "type"), Objects.requireNonNull(profile, "profile"));
    }

    public static synchronized EntityProfile profile(EntityType<?> type) {
        return type == null ? null : PROFILES.get(type);
    }

    public static Proportion proportion(EntityType<?> type, TargetAnchor.SemanticPoint point) {
        EntityProfile custom = profile(type);
        if (custom != null && custom.points().containsKey(point)) {
            return custom.points().get(point);
        }
        return DEFAULT_POINTS.getOrDefault(point, DEFAULT_POINTS.get(TargetAnchor.SemanticPoint.CHEST));
    }

    public static String resolveBoneAlias(EntityType<?> type, String boneName) {
        if (boneName == null || type == null) return boneName;
        EntityProfile custom = profile(type);
        if (custom == null) return boneName;
        return custom.boneAliases().getOrDefault(boneName, boneName);
    }
}
