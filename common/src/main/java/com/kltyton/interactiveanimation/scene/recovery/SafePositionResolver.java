package com.kltyton.interactiveanimation.scene.recovery;

import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Locates a non-suffocating, collision-free fallback position when a scene ends abnormally. */
public final class SafePositionResolver {
    private static final List<Vec3> LOCAL_CANDIDATES = List.of(
            new Vec3(0.0, 0.5, 0.0),
            new Vec3(0.0, 1.0, 0.0),
            new Vec3(0.6, 0.0, 0.0),
            new Vec3(-0.6, 0.0, 0.0),
            new Vec3(0.0, 0.0, 0.6),
            new Vec3(0.0, 0.0, -0.6),
            new Vec3(0.6, 0.5, 0.0),
            new Vec3(-0.6, 0.5, 0.0),
            new Vec3(0.0, 0.5, 0.6),
            new Vec3(0.0, 0.5, -0.6),
            new Vec3(0.0, -0.5, 0.0),
            new Vec3(0.0, 1.5, 0.0)
    );

    private SafePositionResolver() {}

    public static Vec3 findSafePosition(Entity entity, Vec3 currentPos, Vec3 lastSafePos) {
        if (entity == null || currentPos == null) return lastSafePos;
        return chooseBestCandidate(currentPos, lastSafePos, pos -> SceneCollision.isFreeAt(entity, pos));
    }

    /** Pure geometric selector suitable for both runtime and deterministic unit tests. */
    public static Vec3 chooseBestCandidate(Vec3 currentPos, Vec3 lastSafePos, Predicate<Vec3> isFree) {
        if (currentPos == null) return lastSafePos;
        if (isFree.test(currentPos)) return currentPos;
        for (Vec3 offset : LOCAL_CANDIDATES) {
            Vec3 candidate = currentPos.add(offset);
            if (isFree.test(candidate)) return candidate;
        }
        if (lastSafePos != null && isFree.test(lastSafePos)) return lastSafePos;
        return lastSafePos != null ? lastSafePos : currentPos;
    }
}
