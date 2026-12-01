package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** Server-side EWMA estimator of each viewer's one-way network transit latency (in ms). */
public final class NetworkLatencyTracker {
    private static final double ALPHA = 0.25;
    private static final int MAX_ONE_WAY_MS = 250;

    private final Map<UUID, Double> smoothedOneWayMs = new HashMap<>();
    private final Map<UUID, Double> smoothedJitterMs = new HashMap<>();

    public short sampleOneWayMs(ServerPlayer player) {
        if (player == null) return 0;
        int rttMs = EntityMetricsCompat.playerLatencyMs(player);
        return update(player.getUUID(), rttMs);
    }

    /** Pure update method for deterministic unit testing and runtime reuse. */
    public short update(UUID playerId, int rttMs) {
        double rawOneWay = Math.max(0.0, Math.min(MAX_ONE_WAY_MS, rttMs * 0.5));
        Double previous = smoothedOneWayMs.get(playerId);
        double next = previous == null ? rawOneWay : previous + (rawOneWay - previous) * ALPHA;
        smoothedOneWayMs.put(playerId, next);
        if (previous != null) {
            double delta = Math.abs(rawOneWay - previous);
            double prevJitter = smoothedJitterMs.getOrDefault(playerId, 0.0);
            smoothedJitterMs.put(playerId, prevJitter + (delta - prevJitter) * ALPHA);
        } else {
            smoothedJitterMs.putIfAbsent(playerId, 0.0);
        }
        return (short) Math.max(0, Math.min(MAX_ONE_WAY_MS, Math.round(next)));
    }

    public double jitterMs(UUID playerId) {
        return playerId == null ? 0.0 : smoothedJitterMs.getOrDefault(playerId, 0.0);
    }

    public double oneWaySeconds(UUID playerId) {
        return playerId == null ? 0.0 : smoothedOneWayMs.getOrDefault(playerId, 0.0) / 1000.0;
    }

    public void remove(UUID playerId) {
        if (playerId != null) {
            smoothedOneWayMs.remove(playerId);
            smoothedJitterMs.remove(playerId);
        }
    }

    public void clear() {
        smoothedOneWayMs.clear();
        smoothedJitterMs.clear();
    }
}
