package com.kltyton.interactiveanimation.scene.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Exact {@link VoxelShape} collision-geometry scanner for slabs, stairs, snow layers, fences,
 * trapdoors, and ceiling undersides (A10).
 */
public final class VoxelShapeScanner {
    public enum SurfaceKind {
        PASSABLE,
        FULL_SOLID,
        SLAB_OR_STEP,
        STAIRS,
        TALL_OBSTACLE
    }

    public record SurfaceSample(double worldTopY, double localHeight, SurfaceKind kind, boolean hasSupport) {
        public static final SurfaceSample NONE = new SurfaceSample(Double.NaN, 0.0, SurfaceKind.PASSABLE, false);
    }

    private VoxelShapeScanner() {}

    /**
     * Samples the exact {@link VoxelShape} top surface inside {@code pos} at horizontal world coordinates {@code (wx, wz)}.
     * Properly handles multi-box shapes such as stairs (upper + lower treads) and partial blocks.
     */
    public static SurfaceSample sampleBlockSurface(Level level, BlockPos pos, double wx, double wz) {
        if (level == null || pos == null) return SurfaceSample.NONE;
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return SurfaceSample.NONE;

        double lx = Math.max(0.0, Math.min(1.0, wx - pos.getX()));
        double lz = Math.max(0.0, Math.min(1.0, wz - pos.getZ()));
        double bestLocalY = Double.NaN;
        for (AABB box : shape.toAabbs()) {
            if (lx >= box.minX - 1.0e-4 && lx <= box.maxX + 1.0e-4
                    && lz >= box.minZ - 1.0e-4 && lz <= box.maxZ + 1.0e-4) {
                if (Double.isNaN(bestLocalY) || box.maxY > bestLocalY) {
                    bestLocalY = box.maxY;
                }
            }
        }
        if (Double.isNaN(bestLocalY)) {
            bestLocalY = shape.max(Direction.Axis.Y);
        }
        SurfaceKind kind = classify(state, bestLocalY);
        return new SurfaceSample(pos.getY() + bestLocalY, bestLocalY, kind, true);
    }

    /**
     * Finds the highest exact support surface within {@code [footY - maxDrop, footY + maxStepUp]} at {@code (wx, wz)}.
     */
    public static SurfaceSample findSupportSurface(Level level, double wx, double footY, double wz,
                                                   double maxStepUp, double maxDrop) {
        if (level == null) return SurfaceSample.NONE;
        int bx = (int) Math.floor(wx);
        int bz = (int) Math.floor(wz);
        int topBlockY = (int) Math.floor(footY + Math.max(0.0, maxStepUp));
        int minBlockY = (int) Math.floor(footY - Math.max(0.0, maxDrop) - 1.0);
        for (int y = topBlockY; y >= minBlockY; y--) {
            SurfaceSample sample = sampleBlockSurface(level, new BlockPos(bx, y, bz), wx, wz);
            if (!sample.hasSupport()) continue;
            double delta = sample.worldTopY() - footY;
            if (delta <= maxStepUp + 1.0e-4 && delta >= -maxDrop - 1.0e-4) {
                return sample;
            }
        }
        return SurfaceSample.NONE;
    }

    /** Measures exact vertical clearance above {@code footPos} up to {@code maxProbe} blocks using collision VoxelShapes. */
    public static double measureCeilingClearance(Level level, Vec3 footPos, double maxProbe) {
        if (level == null || footPos == null || maxProbe <= 0.0) return maxProbe;
        int bx = (int) Math.floor(footPos.x);
        int bz = (int) Math.floor(footPos.z);
        double lx = Math.max(0.0, Math.min(1.0, footPos.x - bx));
        double lz = Math.max(0.0, Math.min(1.0, footPos.z - bz));
        int startY = (int) Math.floor(footPos.y + 0.05);
        int endY = (int) Math.ceil(footPos.y + maxProbe);
        double lowestCeiling = footPos.y + maxProbe;
        for (int y = startY; y <= endY; y++) {
            BlockPos pos = new BlockPos(bx, y, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            for (AABB box : shape.toAabbs()) {
                if (lx >= box.minX - 1.0e-4 && lx <= box.maxX + 1.0e-4
                        && lz >= box.minZ - 1.0e-4 && lz <= box.maxZ + 1.0e-4) {
                    double bottom = y + box.minY;
                    double top = y + box.maxY;
                    // Ignore step-height floor geometry (e.g., upper tread of a stair or slab <= 0.65 above feet).
                    if (top <= footPos.y + 0.65) continue;
                    if (bottom >= footPos.y + 0.05 && bottom < lowestCeiling) {
                        lowestCeiling = bottom;
                    }
                }
            }
        }
        return Math.max(0.0, lowestCeiling - footPos.y);
    }

    public static SurfaceKind classify(BlockState state, double localHeight) {
        if (localHeight <= 1.0e-4) return SurfaceKind.PASSABLE;
        if (state.getBlock() instanceof StairBlock) return SurfaceKind.STAIRS;
        if (state.getBlock() instanceof SlabBlock || (localHeight > 0.0 && localHeight < 0.99)) {
            return SurfaceKind.SLAB_OR_STEP;
        }
        if (localHeight > 1.05) return SurfaceKind.TALL_OBSTACLE;
        return SurfaceKind.FULL_SOLID;
    }
}
