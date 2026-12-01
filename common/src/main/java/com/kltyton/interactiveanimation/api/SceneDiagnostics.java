package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.api.compat.ExternalPoseBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free unified performance statistics and debug inspection interface (C15).
 *
 * <p>Provides a zero-allocation, thread-safe snapshot of AnimCue runtime health across server
 * ticks, client ticks, network delta suppression, authoritative event deduplication, hot-reload
 * migrations, and active ecosystem bridges.</p>
 */
public final class SceneDiagnostics {
    private static final AtomicInteger ACTIVE_SERVER_SCENES = new AtomicInteger();
    private static final AtomicInteger ACTIVE_CLIENT_SCENES = new AtomicInteger();
    private static final AtomicInteger ACTIVE_RENDER_SNAPSHOTS = new AtomicInteger();
    private static final AtomicLong LAST_SERVER_TICK_NANOS = new AtomicLong();
    private static final AtomicLong LAST_CLIENT_TICK_NANOS = new AtomicLong();
    private static final AtomicLong FRAMES_SENT = new AtomicLong();
    private static final AtomicLong FRAMES_DELTA_SUPPRESSED = new AtomicLong();
    private static final AtomicLong AUTHORITATIVE_EVENTS_DISPATCHED = new AtomicLong();
    private static final AtomicLong DUPLICATE_EVENTS_BLOCKED = new AtomicLong();
    private static final AtomicLong RELOAD_MIGRATIONS = new AtomicLong();
    private static final AtomicLong RELOAD_ABORTS = new AtomicLong();

    private SceneDiagnostics() {}

    public record Snapshot(int activeServerScenes,
                           int activeClientScenes,
                           int activeRenderSnapshots,
                           double lastServerTickMillis,
                           double lastClientTickMillis,
                           long framesSent,
                           long framesDeltaSuppressed,
                           long authoritativeEventsDispatched,
                           long duplicateEventsBlocked,
                           long reloadMigrations,
                           long reloadAborts,
                           int externalPoseBridgeCount,
                           int worldFrameProviderCount) {
        public double deltaSuppressionRatio() {
            long total = framesSent + framesDeltaSuppressed;
            return total == 0 ? 0.0 : (double) framesDeltaSuppressed / total;
        }
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                ACTIVE_SERVER_SCENES.get(),
                ACTIVE_CLIENT_SCENES.get(),
                ACTIVE_RENDER_SNAPSHOTS.get(),
                LAST_SERVER_TICK_NANOS.get() / 1_000_000.0,
                LAST_CLIENT_TICK_NANOS.get() / 1_000_000.0,
                FRAMES_SENT.get(),
                FRAMES_DELTA_SUPPRESSED.get(),
                AUTHORITATIVE_EVENTS_DISPATCHED.get(),
                DUPLICATE_EVENTS_BLOCKED.get(),
                RELOAD_MIGRATIONS.get(),
                RELOAD_ABORTS.get(),
                ExternalPoseBridgeRegistry.entries().size(),
                WorldFrameRegistry.providers().size());
    }

    public static void recordServerTick(int activeScenes, long elapsedNanos) {
        ACTIVE_SERVER_SCENES.set(Math.max(0, activeScenes));
        LAST_SERVER_TICK_NANOS.set(Math.max(0L, elapsedNanos));
    }

    public static void recordClientTick(int activeScenes, int snapshotCount, long elapsedNanos) {
        ACTIVE_CLIENT_SCENES.set(Math.max(0, activeScenes));
        ACTIVE_RENDER_SNAPSHOTS.set(Math.max(0, snapshotCount));
        LAST_CLIENT_TICK_NANOS.set(Math.max(0L, elapsedNanos));
    }

    public static void recordFrameSent() {
        FRAMES_SENT.incrementAndGet();
    }

    public static void recordFrameSuppressed() {
        FRAMES_DELTA_SUPPRESSED.incrementAndGet();
    }

    public static void recordAuthoritativeEvent(boolean dispatched) {
        if (dispatched) AUTHORITATIVE_EVENTS_DISPATCHED.incrementAndGet();
        else DUPLICATE_EVENTS_BLOCKED.incrementAndGet();
    }

    public static void recordReloadOutcome(boolean migrated) {
        if (migrated) RELOAD_MIGRATIONS.incrementAndGet();
        else RELOAD_ABORTS.incrementAndGet();
    }

    public static void resetCounters() {
        ACTIVE_SERVER_SCENES.set(0);
        ACTIVE_CLIENT_SCENES.set(0);
        ACTIVE_RENDER_SNAPSHOTS.set(0);
        LAST_SERVER_TICK_NANOS.set(0);
        LAST_CLIENT_TICK_NANOS.set(0);
        FRAMES_SENT.set(0);
        FRAMES_DELTA_SUPPRESSED.set(0);
        AUTHORITATIVE_EVENTS_DISPATCHED.set(0);
        DUPLICATE_EVENTS_BLOCKED.set(0);
        RELOAD_MIGRATIONS.set(0);
        RELOAD_ABORTS.set(0);
    }
}
