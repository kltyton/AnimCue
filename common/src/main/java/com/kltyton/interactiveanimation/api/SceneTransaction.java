package com.kltyton.interactiveanimation.api;

import java.util.Objects;
import java.util.UUID;

/**
 * Atomic server-side scene transaction protocol (A01).
 * Guarantees that multi-participant validation, conflict preemption, control lease acquisition, and start broadcast
 * either commit atomically or roll back with zero leaked leases or disrupted existing scenes.
 */
public final class SceneTransaction {
    private SceneTransaction() {}

    public enum Phase {
        PREFLIGHT,
        RESERVED,
        COMMITTED,
        ROLLED_BACK,
        ABORTED
    }

    public enum AbortReason {
        NONE,
        WRONG_THREAD,
        NETWORK_UNAVAILABLE,
        INVALID_SUBJECT,
        UNKNOWN_SCENE,
        UNAVAILABLE_ENTITY,
        DUPLICATE_ENTITY,
        MISSING_CLIENT_NETWORK,
        PRIORITY_REJECTED,
        CARRIER_UNAVAILABLE,
        ALIGNMENT_FAILED,
        PATH_BLOCKED,
        RECOVERY_TRIGGERED,
        RELOAD_INCOMPATIBLE,
        EXCEPTION,
        CANCELLED
    }

    /** Immutable outcome receipt returned by transactional scene launches. */
    public record Receipt(UUID transactionId, UUID sessionId, SceneId sceneId,
                          Phase phase, AbortReason abortReason, String detail,
                          long serverTick, SceneHandle handle) {
        public Receipt {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(phase, "phase");
            abortReason = abortReason == null ? AbortReason.NONE : abortReason;
            detail = detail == null ? "" : detail;
        }

        public boolean committed() {
            return phase == Phase.COMMITTED && handle != null;
        }

        public static Receipt committed(UUID txId, SceneHandle handle, long serverTick) {
            return new Receipt(txId, handle.sessionId(), handle.sceneId(),
                    Phase.COMMITTED, AbortReason.NONE, "", serverTick, handle);
        }

        public static Receipt rolledBack(UUID txId, SceneId sceneId, AbortReason reason,
                                         String detail, long serverTick) {
            return new Receipt(txId, null, sceneId, Phase.ROLLED_BACK, reason, detail, serverTick, null);
        }
    }
}
