package com.kltyton.interactiveanimation.scene.recovery;

import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Classifies abnormal runtime conditions (death, disconnect, chunk unload, external teleport, dimension change). */
public final class SceneRecoveryGuard {
    private SceneRecoveryGuard() {}

    public static SceneRecovery.Reason classifyEntity(Entity entity, ServerLevel sceneLevel,
                                                      Vec3 lastExpectedPos, double teleportThreshold) {
        if (entity == null) return SceneRecovery.Reason.ENTITY_REMOVED;
        boolean alive = entity.isAlive();
        boolean removed = entity.isRemoved();
        Entity.RemovalReason removal = entity.getRemovalReason();
        boolean unloadedChunk = removal == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || removal == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
        boolean killed = removal == Entity.RemovalReason.KILLED;
        boolean changedDim = removal == Entity.RemovalReason.CHANGED_DIMENSION
                || (sceneLevel != null && entity.level() != sceneLevel);
        boolean disconnected = entity instanceof ServerPlayer player
                && sceneLevel != null && !sceneLevel.players().contains(player);
        boolean chunkLoaded = sceneLevel == null || EntityMetricsCompat.isPositionLoaded(sceneLevel, entity.blockPosition());
        double jumpDist = lastExpectedPos == null ? 0.0 : entity.position().distanceTo(lastExpectedPos);
        return classifyFlags(alive && !killed, removed, unloadedChunk, changedDim, disconnected,
                chunkLoaded, jumpDist, teleportThreshold);
    }

    /** Pure deterministic classification for both runtime and unit tests. */
    public static SceneRecovery.Reason classifyFlags(boolean alive, boolean removed, boolean unloadedChunk,
                                                     boolean changedDimension, boolean disconnected,
                                                     boolean chunkLoaded, double externalJumpDistance,
                                                     double teleportThreshold) {
        if (!alive) return SceneRecovery.Reason.DEATH;
        if (changedDimension) return SceneRecovery.Reason.DIMENSION_CHANGE;
        if (disconnected) return SceneRecovery.Reason.DISCONNECT;
        if (unloadedChunk || !chunkLoaded) return SceneRecovery.Reason.CHUNK_UNLOAD;
        if (removed) return SceneRecovery.Reason.ENTITY_REMOVED;
        if (teleportThreshold > 0.0 && Double.isFinite(externalJumpDistance)
                && externalJumpDistance > teleportThreshold) {
            return SceneRecovery.Reason.TELEPORT;
        }
        return null;
    }
}
