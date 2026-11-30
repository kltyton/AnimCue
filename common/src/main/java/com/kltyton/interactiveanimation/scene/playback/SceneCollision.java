package com.kltyton.interactiveanimation.scene.playback;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class SceneCollision {
    private static final double EPSILON_SQUARED = 1e-7;

    private SceneCollision() {}

    public static boolean canApproach(Entity entity, Vec3 from, Vec3 to) {
        Vec3 wanted = to.subtract(from);
        var box = entity.getBoundingBox().move(from.subtract(entity.position()));
        Vec3 allowed = Entity.collideBoundingBox(entity, wanted, box, entity.level(), List.of());
        return allowed.distanceToSqr(wanted) <= EPSILON_SQUARED;
    }

    /** Resolves a step along world geometry, sliding along solid faces when blocked. */
    public static Vec3 resolveSlide(Entity entity, Vec3 from, Vec3 to) {
        if (entity == null || entity.level() == null) return to;
        Vec3 wanted = to.subtract(from);
        if (wanted.lengthSqr() <= EPSILON_SQUARED) return to;
        var box = entity.getBoundingBox().move(from.subtract(entity.position()));
        Vec3 allowed = Entity.collideBoundingBox(entity, wanted, box, entity.level(), List.of());
        return from.add(allowed);
    }

    /** Returns true if placing the entity's bounding box at {@code position} has no solid block collisions. */
    public static boolean isFreeAt(Entity entity, Vec3 position) {
        if (entity == null || entity.level() == null) return true;
        var box = entity.getBoundingBox().move(position.subtract(entity.position()));
        return entity.level().noCollision(entity, box);
    }

    /** Resolves movement with automatic step-up across slabs/stairs and optional ground snap. */
    public static Vec3 resolveStepAndSlide(Entity entity, Vec3 from, Vec3 to,
                                           double maxStepUp, double maxStepDown, boolean snapToGround) {
        if (entity == null || entity.level() == null) return to;
        return com.kltyton.interactiveanimation.scene.terrain.TerrainSensor.resolveStepAndSlide(
                entity.level(), entity, from, to, maxStepUp, maxStepDown, snapToGround);
    }

    /** Resolves movement with local left/right obstacle detouring when blocked. */
    public static Vec3 resolveDetour(Entity entity, Vec3 from, Vec3 to, double maxStepUp) {
        if (entity == null || entity.level() == null) return to;
        return com.kltyton.interactiveanimation.scene.terrain.TerrainSensor.resolveDetour(
                entity.level(), entity, from, to, maxStepUp);
    }
}
