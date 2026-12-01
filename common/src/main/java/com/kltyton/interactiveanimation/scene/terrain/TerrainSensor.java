package com.kltyton.interactiveanimation.scene.terrain;

import com.kltyton.interactiveanimation.scene.playback.SceneCollision;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 3D vanilla terrain, VoxelShape surface, slope, ceiling, hazard, and detour sensor.
 */
public final class TerrainSensor {
    private static final double EPSILON = 1e-5;
    private static final double DEFAULT_PROBE_DISTANCE = 2.5;
    private static final double DEFAULT_CEILING_PROBE = 4.0;
    private static final double[] DETOUR_ANGLES_DEG = {25.0, -25.0, 50.0, -50.0, 75.0, -75.0};

    private TerrainSensor() {}

    /**
     * Samples the highest solid VoxelShape top surface under {@code (x, z)} within {@code [refY - maxStepDown, refY + maxStepUp]}.
     * Accurately handles slabs, stairs, snow layers, carpets, and partial collision blocks.
     *
     * @return ground Y coordinate, or {@link Double#NaN} if no supporting surface exists in range
     */
    public static double sampleGroundY(Level level, double x, double refY, double z,
                                       double maxStepUp, double maxStepDown) {
        if (level == null) return refY;
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int topY = (int) Math.floor(refY + Math.max(0.0, maxStepUp) + 0.5);
        int botY = (int) Math.floor(refY - Math.max(0.0, maxStepDown) - 1.0);
        double bestY = Double.NaN;
        double localX = x - bx;
        double localZ = z - bz;
        var cursor = new BlockPos.MutableBlockPos();

        for (int y = topY; y >= botY; y--) {
            cursor.set(bx, y, bz);
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) continue;
            VoxelShape shape = state.getCollisionShape(level, cursor);
            if (shape.isEmpty()) continue;
            double surface = highestSurfaceAt(shape, y, localX, localZ);
            if (Double.isNaN(surface)) continue;
            if (surface <= refY + maxStepUp + 0.05 && surface >= refY - maxStepDown - 0.05) {
                if (Double.isNaN(bestY) || surface > bestY) {
                    bestY = surface;
                }
            }
        }
        return bestY;
    }

    private static double highestSurfaceAt(VoxelShape shape, int blockY, double localX, double localZ) {
        double best = Double.NaN;
        for (AABB box : shape.toAabbs()) {
            if (localX >= box.minX - 0.15 && localX <= box.maxX + 0.15
                    && localZ >= box.minZ - 0.15 && localZ <= box.maxZ + 0.15) {
                double top = blockY + box.maxY;
                if (Double.isNaN(best) || top > best) best = top;
            }
        }
        return best;
    }

    /**
     * Probes 3D terrain around {@code origin} along {@code yaw} (degrees, MC convention).
     */
    public static TerrainProfile probe(Level level, Entity entity, Vec3 origin, float yaw) {
        if (level == null || origin == null) return TerrainProfile.FLAT_OPEN;
        double groundY = sampleGroundY(level, origin.x, origin.y, origin.z, 1.25, 2.0);
        boolean hasGround = !Double.isNaN(groundY);
        double effectiveGround = hasGround ? groundY : origin.y;

        double rad = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
        Vec3 right = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));

        Vec3 slopeNormal = estimateSlopeNormal(level, origin.x, effectiveGround, origin.z, forward, right);
        double slopeAngleDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, slopeNormal.y))));

        double frontWall = probeWallDistance(level, entity, origin, forward, DEFAULT_PROBE_DISTANCE);
        double backWall = probeWallDistance(level, entity, origin, forward.scale(-1.0), DEFAULT_PROBE_DISTANCE);

        // Ledge drop check 1.0 block ahead along forward vector.
        Vec3 ahead = origin.add(forward.scale(1.0));
        double aheadGround = sampleGroundY(level, ahead.x, effectiveGround, ahead.z, 1.0, 6.0);
        double ledgeDrop = Double.isNaN(aheadGround) ? 6.0 : Math.max(0.0, effectiveGround - aheadGround);

        double ceiling = probeCeilingClearance(level, entity, origin, DEFAULT_CEILING_PROBE);
        boolean inWater = isInWater(level, origin);
        boolean inAir = !hasGround || (origin.y - effectiveGround) > 0.35;
        boolean hazard = isHazardousAt(level, origin) || isHazardousAt(level, ahead);

        return new TerrainProfile(effectiveGround, hasGround, slopeNormal, slopeAngleDeg,
                frontWall, backWall, ledgeDrop, ceiling, inWater, inAir, hazard);
    }

    /**
     * Resolves a horizontal step with automatic step-up across slabs/stairs and optional ground snap.
     */
    public static Vec3 resolveStepAndSlide(Level level, Entity entity, Vec3 from, Vec3 to,
                                           double maxStepUp, double maxStepDown, boolean snapToGround) {
        if (level == null || entity == null) return to;
        Vec3 wanted = to.subtract(from);
        if (wanted.lengthSqr() <= EPSILON) return to;

        Vec3 slid = SceneCollision.resolveSlide(entity, from, to);
        double flatWanted = Math.hypot(wanted.x, wanted.z);
        double flatMoved = Math.hypot(slid.x - from.x, slid.z - from.z);

        // If blocked horizontally and step-up is allowed, attempt lifting by maxStepUp then dropping onto VoxelShape.
        if (maxStepUp > 0.05 && flatWanted > 1.0e-4 && flatMoved < flatWanted * 0.85) {
            double baseY = Math.max(from.y, to.y);
            Vec3 liftedFrom = new Vec3(from.x, baseY + maxStepUp, from.z);
            if (SceneCollision.isFreeAt(entity, liftedFrom)) {
                Vec3 liftedTo = new Vec3(to.x, baseY + maxStepUp, to.z);
                Vec3 liftedMoved = SceneCollision.resolveSlide(entity, liftedFrom, liftedTo);
                double liftedFlat = Math.hypot(liftedMoved.x - from.x, liftedMoved.z - from.z);
                if (liftedFlat > flatMoved + 1.0e-4) {
                    Vec3 dropped = SceneCollision.resolveSlide(
                            entity, liftedMoved, new Vec3(liftedMoved.x, Math.min(from.y, to.y), liftedMoved.z));
                    if (dropped.y <= liftedMoved.y + EPSILON && SceneCollision.isFreeAt(entity, dropped)) {
                        return dropped;
                    }
                    double ground = sampleGroundY(level, liftedMoved.x, baseY, liftedMoved.z, maxStepUp, maxStepDown);
                    if (!Double.isNaN(ground)) {
                        Vec3 snapped = new Vec3(liftedMoved.x, ground, liftedMoved.z);
                        if (SceneCollision.isFreeAt(entity, snapped)) {
                            return snapped;
                        }
                    }
                    return liftedMoved;
                }
            }
        }

        if (snapToGround) {
            double ground = sampleGroundY(level, slid.x, slid.y, slid.z, maxStepUp, maxStepDown);
            if (!Double.isNaN(ground) && Math.abs(ground - slid.y) <= Math.max(maxStepUp, maxStepDown)) {
                Vec3 snapped = new Vec3(slid.x, ground, slid.z);
                if (SceneCollision.isFreeAt(entity, snapped)) {
                    return snapped;
                }
            }
        }
        return slid;
    }

    /**
     * Local detour steering when a direct step is blocked: scans left/right yaw offsets for an unobstructed path.
     */
    public static Vec3 resolveDetour(Level level, Entity entity, Vec3 from, Vec3 to, double maxStepUp) {
        if (level == null || entity == null) return to;
        Vec3 direct = resolveStepAndSlide(level, entity, from, to, maxStepUp, 0.5, false);
        Vec3 wanted = to.subtract(from);
        double wantedLen = Math.hypot(wanted.x, wanted.z);
        double directLen = Math.hypot(direct.x - from.x, direct.z - from.z);
        if (wantedLen <= 0.02 || directLen >= wantedLen * 0.88) {
            return direct;
        }

        Vec3 best = direct;
        double bestAdvance = directLen;
        for (double deg : DETOUR_ANGLES_DEG) {
            Vec3 rotated = wanted.yRot((float) Math.toRadians(deg));
            Vec3 candidate = resolveStepAndSlide(level, entity, from, from.add(rotated), maxStepUp, 0.5, false);
            double advance = Math.hypot(candidate.x - from.x, candidate.z - from.z);
            if (advance > bestAdvance + 0.02) {
                bestAdvance = advance;
                best = candidate;
                if (advance >= wantedLen * 0.85) break;
            }
        }
        return best;
    }

    private static Vec3 estimateSlopeNormal(Level level, double x, double y, double z, Vec3 forward, Vec3 right) {
        double d = 0.5;
        double fY = sampleGroundY(level, x + forward.x * d, y, z + forward.z * d, 0.8, 0.8);
        double bY = sampleGroundY(level, x - forward.x * d, y, z - forward.z * d, 0.8, 0.8);
        double rY = sampleGroundY(level, x + right.x * d, y, z + right.z * d, 0.8, 0.8);
        double lY = sampleGroundY(level, x - right.x * d, y, z - right.z * d, 0.8, 0.8);
        double df = (Double.isNaN(fY) ? y : fY) - (Double.isNaN(bY) ? y : bY);
        double dr = (Double.isNaN(rY) ? y : rY) - (Double.isNaN(lY) ? y : lY);
        Vec3 tForward = new Vec3(forward.x * (2.0 * d), df, forward.z * (2.0 * d));
        Vec3 tRight = new Vec3(right.x * (2.0 * d), dr, right.z * (2.0 * d));
        Vec3 normal = tRight.cross(tForward);
        if (normal.y < 0.0) normal = normal.scale(-1.0);
        return normal.lengthSqr() > 1e-8 ? normal.normalize() : new Vec3(0.0, 1.0, 0.0);
    }

    private static double probeWallDistance(Level level, Entity entity, Vec3 origin, Vec3 dir, double maxDist) {
        Vec3 wanted = dir.scale(maxDist);
        if (entity != null) {
            AABB box = entity.getBoundingBox().move(origin.subtract(entity.position()));
            Vec3 allowed = Entity.collideBoundingBox(entity, wanted, box, level, List.of());
            double moved = Math.hypot(allowed.x, allowed.z);
            return moved >= maxDist - 0.05 ? Double.POSITIVE_INFINITY : moved;
        }
        // Fallback probe without entity instance (uses a small 0.6x1.8 column).
        AABB box = new AABB(origin.x - 0.3, origin.y + 0.1, origin.z - 0.3,
                origin.x + 0.3, origin.y + 1.8, origin.z + 0.3);
        Vec3 allowed = Entity.collideBoundingBox((Entity) null, wanted, box, level, List.of());
        double moved = Math.hypot(allowed.x, allowed.z);
        return moved >= maxDist - 0.05 ? Double.POSITIVE_INFINITY : moved;
    }

    private static double probeCeilingClearance(Level level, Entity entity, Vec3 origin, double maxProbe) {
        AABB base = entity != null
                ? entity.getBoundingBox().move(origin.subtract(entity.position()))
                : new AABB(origin.x - 0.3, origin.y, origin.z - 0.3, origin.x + 0.3, origin.y + 0.5, origin.z + 0.3);
        double entityHeight = base.getYsize();
        Vec3 allowed = Entity.collideBoundingBox(entity, new Vec3(0.0, maxProbe, 0.0), base, level, List.of());
        return allowed.y >= maxProbe - 0.05 ? Double.POSITIVE_INFINITY : entityHeight + allowed.y;
    }

    private static boolean isInWater(Level level, Vec3 pos) {
        FluidState fluid = level.getFluidState(BlockPos.containing(pos.x, pos.y + 0.2, pos.z));
        return !fluid.isEmpty() && fluid.isSource() || fluid.getAmount() > 0;
    }

    public static boolean isHazardousAt(Level level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos.x, pos.y + 0.1, pos.z);
        BlockPos below = feet.below();
        return isHazardState(level.getBlockState(feet)) || isHazardState(level.getBlockState(below));
    }

    private static boolean isHazardState(BlockState state) {
        return state.is(Blocks.LAVA)
                || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE);
    }
}
