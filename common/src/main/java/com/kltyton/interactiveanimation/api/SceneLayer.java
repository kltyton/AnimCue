package com.kltyton.interactiveanimation.api;

/**
 * Layering and blending configuration for concurrent multi-scene playback (A15/A16).
 */
public final class SceneLayer {
    private SceneLayer() {}

    public enum BlendMode {
        /** Replaces underlying layers on masked bones (default behavior). */
        OVERRIDE,
        /** Interpolates smoothly over underlying layers by {@code weight} on masked bones. */
        MASKED_BLEND,
        /** Adds delta position/rotation/bend offsets on top of underlying layers without replacing them. */
        ADDITIVE
    }

    /**
     * Per-scene layer specification.
     *
     * @param layerOrder   evaluation order; higher values evaluate on top of lower values (default {@code 0})
     * @param mode         how this layer composes with lower layers on overlapping bones
     * @param mask         which bones, root motion, and camera this layer claims
     * @param weight       layer blend weight in {@code [0, 1]}
     * @param additiveRoot if true and {@code mode == ADDITIVE}, root pose deltas are added onto base root
     */
    public record Config(int layerOrder, BlendMode mode, BoneMask mask, float weight, boolean additiveRoot) {
        public static final Config BASE = new Config(0, BlendMode.OVERRIDE, BoneMask.FULL, 1.0F, false);

        public Config {
            mode = mode == null ? BlendMode.OVERRIDE : mode;
            mask = mask == null ? BoneMask.FULL : mask;
            if (!Float.isFinite(weight) || weight < 0.0F || weight > 1.0F) {
                throw new IllegalArgumentException("layer weight must be in [0, 1]");
            }
        }

        public static Config upperBodyOverlay(int layerOrder, float weight) {
            return new Config(layerOrder, BlendMode.MASKED_BLEND, BoneMask.UPPER_BODY, weight, false);
        }

        public static Config additiveOverlay(int layerOrder, BoneMask mask, float weight) {
            return new Config(layerOrder, BlendMode.ADDITIVE, mask, weight, false);
        }

        public boolean isAdditive() {
            return mode == BlendMode.ADDITIVE;
        }
    }
}
