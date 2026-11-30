package com.kltyton.interactiveanimation.api;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Exception recovery policies and structured lifecycle events for abnormal scene termination. */
public final class SceneRecovery {
    private SceneRecovery() {}

    public enum Reason {
        DEATH,
        DISCONNECT,
        CHUNK_UNLOAD,
        TELEPORT,
        DIMENSION_CHANGE,
        ENTITY_REMOVED,
        CARRIER_LOST,
        SUBJECT_INVALID,
        CLIENT_TIMEOUT,
        PREEMPTED,
        CANCELLED
    }

    public enum Action {
        /** Immediately cancel the entire scene, release all leases, and restore safe positions if enabled. */
        CANCEL_SCENE,
        /** Detach only the affected non-critical role while letting the remaining scene continue. */
        DETACH_ROLE,
        /** Ignore the anomaly and continue playback (only valid for non-fatal triggers such as TELEPORT). */
        IGNORE
    }

    public record Policy(boolean restoreSafePosition, double teleportThreshold, int clientStaleTimeoutTicks,
                         Set<String> optionalRoles, Map<Reason, Action> actions) {
        public static final Policy DEFAULT = new Policy(true, 4.0, 40, Set.of(), Map.of());

        public Policy {
            if (!Double.isFinite(teleportThreshold) || teleportThreshold < 0.0) {
                throw new IllegalArgumentException("teleportThreshold must be >= 0");
            }
            if (clientStaleTimeoutTicks < 5) {
                throw new IllegalArgumentException("clientStaleTimeoutTicks must be >= 5");
            }
            optionalRoles = Set.copyOf(optionalRoles == null ? Set.of() : optionalRoles);
            actions = Map.copyOf(actions == null ? Map.of() : actions);
        }

        public Action actionFor(Reason reason, String role) {
            Action configured = actions.get(reason);
            if (configured != null) {
                if (configured == Action.DETACH_ROLE && (role == null || role.isBlank())) {
                    return Action.CANCEL_SCENE;
                }
                return configured;
            }
            if (role != null && optionalRoles.contains(role) && reason != Reason.SUBJECT_INVALID && reason != Reason.CLIENT_TIMEOUT) {
                return Action.DETACH_ROLE;
            }
            return Action.CANCEL_SCENE;
        }

        public Policy withRestoreSafePosition(boolean restore) {
            return new Policy(restore, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, actions);
        }

        public Policy withTeleportThreshold(double blocks) {
            return new Policy(restoreSafePosition, blocks, clientStaleTimeoutTicks, optionalRoles, actions);
        }

        public Policy withClientTimeout(int ticks) {
            return new Policy(restoreSafePosition, teleportThreshold, ticks, optionalRoles, actions);
        }

        public Policy withOptionalRole(String role) {
            var next = new HashSet<>(optionalRoles);
            next.add(Objects.requireNonNull(role, "role"));
            return new Policy(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, next, actions);
        }

        public Policy onReason(Reason reason, Action action) {
            var next = new EnumMap<Reason, Action>(Reason.class);
            next.putAll(actions);
            next.put(Objects.requireNonNull(reason, "reason"), Objects.requireNonNull(action, "action"));
            return new Policy(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, next);
        }
    }

    public record Event(SceneHandle playback, Reason reason, String role, Entity entity,
                        Vec3 restoredPosition, boolean sceneCancelled) {}
}
