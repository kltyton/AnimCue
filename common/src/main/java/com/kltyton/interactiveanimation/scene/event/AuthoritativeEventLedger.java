package com.kltyton.interactiveanimation.scene.event;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative idempotent keyframe event ledger (A02).
 * Guarantees that damage cues, item/prop handoffs, skill markers, and sound/particle triggers fire
 * at most once per {@code (sessionId, epoch, cueKind, cueIndex, quantizedTimestamp)} even across
 * low-TPS catchup ticks, hot-reload migrations, or duplicate client requests.
 */
public final class AuthoritativeEventLedger {
    public enum CueKind {
        MARKER,
        SOUND,
        PARTICLE,
        BRANCH,
        STATE_TRANSITION,
        PROP_TRANSFER
    }

    private record EventKey(UUID sessionId, int epoch, CueKind kind, int index, long millisKey) {}

    private final UUID sessionId;
    private final Set<EventKey> executed = ConcurrentHashMap.newKeySet();
    private volatile int epoch;

    public AuthoritativeEventLedger(UUID sessionId) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
    }

    /**
     * Attempts to claim execution of an authoritative cue.
     *
     * @return {@code true} only the first time this cue is claimed in the current epoch; {@code false} if already fired.
     */
    public boolean tryClaim(CueKind kind, int index, double seconds) {
        Objects.requireNonNull(kind, "kind");
        long millis = Math.round(seconds * 1000.0);
        return executed.add(new EventKey(sessionId, epoch, kind, index, millis));
    }

    public boolean wasClaimed(CueKind kind, int index, double seconds) {
        Objects.requireNonNull(kind, "kind");
        long millis = Math.round(seconds * 1000.0);
        return executed.contains(new EventKey(sessionId, epoch, kind, index, millis));
    }

    /** Advances the playback epoch (e.g. on branch switch or looping state restart) so new clip cues can fire cleanly. */
    public int advanceEpoch() {
        return ++epoch;
    }

    public int epoch() {
        return epoch;
    }

    public int claimedCount() {
        return executed.size();
    }

    public void clear() {
        executed.clear();
    }
}
