package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Bounded server-side historical pose & timeline ring buffer for finite-horizon latency compensation rewind (A04).
 * Enables authoritative hit, grab, and QTE validation to sample where participants were at
 * {@code currentTime - clamp(oneWayLatency, 0, maxRewindSeconds)}.
 */
public final class ServerPoseHistory {
    public static final int DEFAULT_CAPACITY = 40;
    public static final double DEFAULT_MAX_REWIND_SECONDS = 0.5;

    public record Snapshot(long serverTick, double sceneSeconds, Map<String, BoneTrack.Pose> rolePoses) {
        public Snapshot {
            rolePoses = Map.copyOf(rolePoses);
        }
    }

    private final int capacity;
    private final double maxRewindSeconds;
    private final Deque<Snapshot> buffer = new ArrayDeque<>();

    public ServerPoseHistory() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_REWIND_SECONDS);
    }

    public ServerPoseHistory(int capacity, double maxRewindSeconds) {
        this.capacity = Math.max(4, capacity);
        this.maxRewindSeconds = Math.max(0.0, maxRewindSeconds);
    }

    public void record(long serverTick, double sceneSeconds, Map<String, BoneTrack.Pose> rolePoses) {
        if (rolePoses == null) return;
        if (buffer.size() >= capacity) buffer.removeFirst();
        buffer.addLast(new Snapshot(serverTick, sceneSeconds, rolePoses));
    }

    /**
     * Rewinds by {@code requestedRewindSeconds} (clamped to {@code [0, maxRewindSeconds]}) relative to the latest
     * recorded scene timestamp and linearly interpolates every participant's pose.
     */
    public Optional<Snapshot> sampleRewound(double requestedRewindSeconds) {
        if (buffer.isEmpty()) return Optional.empty();
        Snapshot latest = buffer.peekLast();
        double rewind = Math.max(0.0, Math.min(maxRewindSeconds, requestedRewindSeconds));
        double targetSeconds = Math.max(0.0, latest.sceneSeconds() - rewind);
        return sampleAtSceneSeconds(targetSeconds);
    }

    /** Samples an interpolated snapshot at an exact historical scene timestamp. */
    public Optional<Snapshot> sampleAtSceneSeconds(double targetSeconds) {
        if (buffer.isEmpty()) return Optional.empty();
        Snapshot prev = null;
        for (Snapshot snap : buffer) {
            if (snap.sceneSeconds() >= targetSeconds - 1.0e-6) {
                if (prev == null) return Optional.of(snap);
                double span = snap.sceneSeconds() - prev.sceneSeconds();
                if (span <= 1.0e-6) return Optional.of(snap);
                double alpha = Math.max(0.0, Math.min(1.0, (targetSeconds - prev.sceneSeconds()) / span));
                return Optional.of(interpolate(prev, snap, alpha, targetSeconds));
            }
            prev = snap;
        }
        return Optional.of(buffer.peekLast());
    }

    public Optional<BoneTrack.Pose> sampleRoleRewound(String role, double requestedRewindSeconds) {
        return sampleRewound(requestedRewindSeconds).map(s -> s.rolePoses().get(role));
    }

    public int size() {
        return buffer.size();
    }

    public double maxRewindSeconds() {
        return maxRewindSeconds;
    }

    public void clear() {
        buffer.clear();
    }

    private static Snapshot interpolate(Snapshot a, Snapshot b, double alpha, double targetSeconds) {
        Map<String, BoneTrack.Pose> blended = new LinkedHashMap<>();
        for (var entry : b.rolePoses().entrySet()) {
            BoneTrack.Pose pa = a.rolePoses().get(entry.getKey());
            BoneTrack.Pose pb = entry.getValue();
            blended.put(entry.getKey(), pa == null ? pb : pa.lerp(pb, alpha));
        }
        long tick = Math.round(a.serverTick() + (b.serverTick() - a.serverTick()) * alpha);
        return new Snapshot(tick, targetSeconds, blended);
    }
}
