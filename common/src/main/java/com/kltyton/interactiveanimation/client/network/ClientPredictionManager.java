package com.kltyton.interactiveanimation.client.network;

import com.kltyton.interactiveanimation.api.SceneBlend;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Tracks zero-latency client-side predicted scenes awaiting server confirmation,
 * promoting matched sessions seamlessly or rolling back on rejection/timeout.
 */
public final class ClientPredictionManager {
    public static final int DEFAULT_CONFIRM_TIMEOUT_TICKS = 6;

    public record Entry(UUID predictionId, UUID localSessionId, int confirmTimeoutTicks,
                        double rollbackBlendSeconds, int elapsedTicks) {
        public Entry tick() {
            return new Entry(predictionId, localSessionId, confirmTimeoutTicks, rollbackBlendSeconds, elapsedTicks + 1);
        }

        public boolean expired() {
            return elapsedTicks >= confirmTimeoutTicks;
        }
    }

    private final Map<UUID, Entry> pending = new LinkedHashMap<>();

    public Entry register(UUID predictionId, UUID localSessionId, int confirmTimeoutTicks, double rollbackBlendSeconds) {
        Objects.requireNonNull(predictionId, "predictionId");
        Objects.requireNonNull(localSessionId, "localSessionId");
        int timeout = Math.max(1, confirmTimeoutTicks);
        double rollback = Math.max(0.0, rollbackBlendSeconds);
        Entry entry = new Entry(predictionId, localSessionId, timeout, rollback, 0);
        pending.put(predictionId, entry);
        return entry;
    }

    /** Consumes and returns the pending prediction if confirmed by server START. */
    public Entry confirm(UUID predictionId) {
        if (predictionId == null) return null;
        return pending.remove(predictionId);
    }

    /** Consumes and returns the pending prediction if explicitly rejected by server. */
    public Entry reject(UUID predictionId) {
        if (predictionId == null) return null;
        return pending.remove(predictionId);
    }

    /** Advances all pending predictions by one client tick and returns any timed-out entries for rollback. */
    public List<Entry> tickAndCollectExpired() {
        if (pending.isEmpty()) return List.of();
        List<Entry> expired = new ArrayList<>();
        var it = pending.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Entry next = e.getValue().tick();
            if (next.expired()) {
                expired.add(next);
                it.remove();
            } else {
                e.setValue(next);
            }
        }
        return expired;
    }

    public boolean isPending(UUID predictionId) {
        return predictionId != null && pending.containsKey(predictionId);
    }

    public int pendingCount() {
        return pending.size();
    }

    public void clear() {
        pending.clear();
    }

    public static SceneBlend.Curve rollbackCurve() {
        return SceneBlend.Curve.EASE_OUT_QUAD;
    }
}
