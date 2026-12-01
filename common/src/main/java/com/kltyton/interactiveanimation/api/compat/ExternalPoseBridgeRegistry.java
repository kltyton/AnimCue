package com.kltyton.interactiveanimation.api.compat;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Zero-reflection SPI for cross-library final pose collaboration (A22).
 *
 * <p>Allows optional ecosystem bridges (such as Kltyton Bedrock Runtime Lite, PAL More Rotation,
 * GeckoLib, or downstream mod runtimes) to expose their final evaluated bone poses and bend angles
 * so AnimCue can read, blend with, or layer over external poses cleanly without reflection.</p>
 */
public final class ExternalPoseBridgeRegistry {
    private static final CopyOnWriteArrayList<Entry> PROVIDERS = new CopyOnWriteArrayList<>();

    private ExternalPoseBridgeRegistry() {}

    /**
     * Immutable final pose sample returned by an external animation runtime for one entity.
     *
     * @param sourceId  identifier of the supplying runtime (e.g., {@code "kbr_lite"}, {@code "pal_more"})
     * @param bones     final local bone poses keyed by bone name (position in px, rotation in deg, scale)
     * @param bends     final bend vectors in degrees keyed by bone name (for PAL More Rotation / bendy rigs)
     */
    public record ExternalPose(String sourceId, Map<String, BoneTrack.Pose> bones, Map<String, Vec3> bends) {
        public static final ExternalPose EMPTY = new ExternalPose("none", Map.of(), Map.of());

        public ExternalPose {
            sourceId = sourceId == null ? "external" : sourceId;
            bones = bones == null ? Map.of() : Map.copyOf(bones);
            bends = bends == null ? Map.of() : Map.copyOf(bends);
        }

        public boolean isEmpty() {
            return bones.isEmpty() && bends.isEmpty();
        }
    }

    @FunctionalInterface
    public interface Provider {
        /**
         * Samples the final pose of {@code entity} from the external runtime at {@code partialTick},
         * or returns {@code null} if this provider does not animate {@code entity}.
         */
        ExternalPose sample(Entity entity, float partialTick);
    }

    public record Entry(String id, int priority, Provider provider) {}

    public static void register(String id, int priority, Provider provider) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(provider, "provider");
        PROVIDERS.removeIf(e -> e.id().equals(id));
        PROVIDERS.add(new Entry(id, priority, provider));
        PROVIDERS.sort(Comparator.comparingInt(Entry::priority).reversed());
    }

    public static void unregister(String id) {
        if (id != null) PROVIDERS.removeIf(e -> e.id().equals(id));
    }

    public static List<Entry> entries() {
        return List.copyOf(PROVIDERS);
    }

    /** Queries registered providers in priority order and returns the first non-empty pose. */
    public static ExternalPose sampleFirst(Entity entity, float partialTick) {
        if (entity == null || PROVIDERS.isEmpty()) return null;
        for (Entry entry : PROVIDERS) {
            try {
                ExternalPose pose = entry.provider().sample(entity, partialTick);
                if (pose != null && !pose.isEmpty()) return pose;
            } catch (RuntimeException ignored) {
                // Defensive isolation: third-party bridge failure never breaks AnimCue rendering.
            }
        }
        return null;
    }

    public static void clear() {
        PROVIDERS.clear();
    }
}
