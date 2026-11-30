package com.kltyton.interactiveanimation.client.anchor;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Client-side per-frame cache of live world-space bone transforms for entities referenced by active scene anchors.
 * Zero-overhead when no active scene subscribes to any entity.
 */
public final class BoneTransformCache {
    public record LiveBone(Vec3 worldPosition, Quaternionf worldRotation, Vec3 worldScale, long frameId) {
        public LiveBone {
            worldRotation = worldRotation == null ? new Quaternionf() : new Quaternionf(worldRotation);
            worldScale = worldScale == null ? new Vec3(1.0, 1.0, 1.0) : worldScale;
        }

        public Quaternionf worldRotation() {
            return new Quaternionf(worldRotation);
        }
    }

    private static final long STALE_FRAMES = 4;
    private static final Map<Integer, Set<String>> SUBSCRIBED = new HashMap<>();
    private static final Map<Integer, Map<String, LiveBone>> CACHE = new HashMap<>();
    private static long currentFrame;

    private BoneTransformCache() {}

    public static synchronized void beginFrame() {
        currentFrame++;
        if (CACHE.isEmpty()) return;
        CACHE.values().removeIf(bones -> {
            bones.values().removeIf(entry -> currentFrame - entry.frameId() > STALE_FRAMES);
            return bones.isEmpty();
        });
    }

    public static synchronized void setSubscriptions(Set<Integer> entityIds) {
        SUBSCRIBED.clear();
        if (entityIds != null) {
            for (Integer id : entityIds) {
                if (id != null) SUBSCRIBED.put(id, Set.of());
            }
        }
        if (SUBSCRIBED.isEmpty()) CACHE.clear();
        else CACHE.keySet().retainAll(SUBSCRIBED.keySet());
    }

    public static synchronized void setDetailedSubscriptions(Map<Integer, Set<String>> entityBones) {
        SUBSCRIBED.clear();
        if (entityBones != null) {
            entityBones.forEach((id, bones) -> {
                if (id != null) SUBSCRIBED.put(id, bones == null ? Set.of() : Set.copyOf(bones));
            });
        }
        if (SUBSCRIBED.isEmpty()) CACHE.clear();
        else CACHE.keySet().retainAll(SUBSCRIBED.keySet());
    }

    public static synchronized boolean isSubscribed(int entityId) {
        return !SUBSCRIBED.isEmpty() && SUBSCRIBED.containsKey(entityId);
    }

    public static synchronized Set<String> subscribedBones(int entityId) {
        Set<String> bones = SUBSCRIBED.get(entityId);
        return bones == null ? Collections.emptySet() : bones;
    }

    public static synchronized void record(int entityId, String boneName, Vec3 worldPos,
                                           Quaternionf worldRot, Vec3 worldScale) {
        if (!SUBSCRIBED.containsKey(entityId) || boneName == null || worldPos == null) return;
        CACHE.computeIfAbsent(entityId, ignored -> new HashMap<>())
                .put(boneName, new LiveBone(worldPos, worldRot, worldScale, currentFrame));
    }

    public static synchronized LiveBone query(int entityId, String boneName) {
        if (boneName == null) return null;
        Map<String, LiveBone> bones = CACHE.get(entityId);
        if (bones == null) return null;
        LiveBone entry = bones.get(boneName);
        if (entry == null || currentFrame - entry.frameId() > STALE_FRAMES) return null;
        return entry;
    }

    public static synchronized void clear() {
        SUBSCRIBED.clear();
        CACHE.clear();
    }
}
