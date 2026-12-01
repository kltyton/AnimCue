package com.kltyton.interactiveanimation.api;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Shared coordinate space definitions and deterministic unit conversions (C04).
 *
 * <p>Conventions aligned across AnimCue, KBR Lite, PAL More Rotation, and LumenFX:</p>
 * <ul>
 *   <li>{@link Space#WORLD}: Minecraft world meters ({@code +X} East, {@code +Y} Up, {@code +Z} South);
 *       entity yaw rotates clockwise around {@code -Y} so {@code yaw=0} faces {@code +Z}.</li>
 *   <li>{@link Space#BEDROCK_MODEL_PX}: Bedrock / Blockbench model pixels ({@code 16 px = 1 block},
 *       {@code +Y} Up); rotations are Euler degrees in intrinsic {@code ZYX} order.</li>
 *   <li>{@link Space#VANILLA_MODEL_PART}: Vanilla {@code ModelPart} space ({@code +Y} Down, origin at
 *       {@code y = 24 px} above entity feet, rotations in radians).</li>
 * </ul>
 */
public final class CoordinateSemantics {
    public static final double PIXELS_PER_BLOCK = 16.0;
    public static final double BLOCKS_PER_PIXEL = 1.0 / PIXELS_PER_BLOCK;
    public static final double VANILLA_MODEL_PIVOT_Y_PX = 24.0;

    public enum Space {
        WORLD,
        ENTITY_LOCAL,
        BEDROCK_MODEL_PX,
        VANILLA_MODEL_PART,
        BONE_LOCAL
    }

    private CoordinateSemantics() {}

    public static Vec3 pixelsToBlocks(Vec3 pixels) {
        return pixels == null ? Vec3.ZERO : pixels.scale(BLOCKS_PER_PIXEL);
    }

    public static Vec3 blocksToPixels(Vec3 blocks) {
        return blocks == null ? Vec3.ZERO : blocks.scale(PIXELS_PER_BLOCK);
    }

    /** Unit horizontal forward vector for Minecraft entity yaw (degrees). */
    public static Vec3 entityYawForward(double yawDegrees) {
        double rad = Math.toRadians(yawDegrees);
        return new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
    }

    /** Converts Bedrock Euler angles in degrees (X, Y, Z) to a JOML quaternion in ZYX order. */
    public static Quaternionf bedrockDegreesToQuaternion(Vec3 eulerDegrees) {
        if (eulerDegrees == null) return new Quaternionf();
        return new Quaternionf().rotationZYX(
                (float) Math.toRadians(eulerDegrees.z),
                (float) Math.toRadians(eulerDegrees.y),
                (float) Math.toRadians(eulerDegrees.x));
    }

    /** Converts a vanilla {@code ModelPart} pixel coordinate to entity-local meters. */
    public static Vec3 modelPartPixelsToEntityLocal(double partX, double partY, double partZ, double entityScale) {
        double scale = (Double.isFinite(entityScale) && entityScale > 0.0) ? entityScale : 1.0;
        return new Vec3(
                (partX * BLOCKS_PER_PIXEL) * scale,
                ((VANILLA_MODEL_PIVOT_Y_PX - partY) * BLOCKS_PER_PIXEL) * scale,
                (-partZ * BLOCKS_PER_PIXEL) * scale);
    }

    /** Normalizes an angle in degrees into {@code [-180, 180)}. */
    public static double wrapDegrees(double degrees) {
        if (!Double.isFinite(degrees)) return 0.0;
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }
}
