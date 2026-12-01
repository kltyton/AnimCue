package com.kltyton.interactiveanimation.client.render;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lock-free double-buffered snapshot store separating tick-thread extraction from render-thread reads (A08/A09).
 * Readers obtain an immutable map reference with zero locking and zero risk of {@code ConcurrentModificationException}.
 */
public final class RenderSnapshotStore {
    private static final AtomicReference<Map<Integer, RenderPoseSnapshot>> PUBLISHED = new AtomicReference<>(Map.of());
    private static final AtomicLong REVISION = new AtomicLong(0L);

    private RenderSnapshotStore() {}

    /** Atomically publishes a newly extracted immutable snapshot map for the render thread. */
    public static long publish(Map<Integer, RenderPoseSnapshot> extracted) {
        long rev = REVISION.incrementAndGet();
        PUBLISHED.set(extracted == null || extracted.isEmpty() ? Map.of() : Map.copyOf(extracted));
        return rev;
    }

    /** Lock-free read of the latest extracted snapshot for {@code entityId}. */
    public static RenderPoseSnapshot get(int entityId) {
        return PUBLISHED.get().get(entityId);
    }

    /** Returns an immutable view of all active entity snapshots in the current published frame. */
    public static Map<Integer, RenderPoseSnapshot> currentFrame() {
        return PUBLISHED.get();
    }

    public static long revision() {
        return REVISION.get();
    }

    public static void clear() {
        REVISION.incrementAndGet();
        PUBLISHED.set(Map.of());
    }
}
