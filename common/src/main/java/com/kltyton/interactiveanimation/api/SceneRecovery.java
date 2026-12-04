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
        IGNORE,
        /**
         * Keep driving the affected role's client-side visual pose after death/removal while immediately
         * releasing server-side physics, movement, and control leases. Real damage, death, XP, and loot
         * drops proceed unmodified while clients continue displaying the role's final authored pose
         * (suppressing vanilla death-tilt and surviving entity removal) until a configured release marker,
         * {@link SceneHandle#detachRole(String)}, or scene completion.
         */
        HOLD_VISUAL_POSE
    }

    public record Policy(boolean restoreSafePosition, double teleportThreshold, int clientStaleTimeoutTicks,
                         Set<String> optionalRoles, Map<Reason, Action> actions,
                         Map<String, Set<String>> visualReleaseMarkers) {
        public static final Policy DEFAULT = new Policy(true, 4.0, 40, Set.of(), Map.of(), Map.of());

        public Policy(boolean restoreSafePosition, double teleportThreshold, int clientStaleTimeoutTicks,
                      Set<String> optionalRoles, Map<Reason, Action> actions) {
            this(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, actions, Map.of());
        }

        public Policy {
            if (!Double.isFinite(teleportThreshold) || teleportThreshold < 0.0) {
                throw new IllegalArgumentException("teleportThreshold must be >= 0");
            }
            if (clientStaleTimeoutTicks < 5) {
                throw new IllegalArgumentException("clientStaleTimeoutTicks must be >= 5");
            }
            optionalRoles = Set.copyOf(optionalRoles == null ? Set.of() : optionalRoles);
            actions = Map.copyOf(actions == null ? Map.of() : actions);
            if (visualReleaseMarkers == null || visualReleaseMarkers.isEmpty()) {
                visualReleaseMarkers = Map.of();
            } else {
                var copy = new java.util.LinkedHashMap<String, Set<String>>();
                visualReleaseMarkers.forEach((k, v) -> {
                    if (k != null && v != null && !v.isEmpty()) {
                        copy.put(k, Set.copyOf(v));
                    }
                });
                visualReleaseMarkers = Map.copyOf(copy);
            }
        }

        public Action actionFor(Reason reason, String role) {
            Action configured = actions.get(reason);
            if (configured != null) {
                if ((configured == Action.DETACH_ROLE || configured == Action.HOLD_VISUAL_POSE)
                        && (role == null || role.isBlank())) {
                    return Action.CANCEL_SCENE;
                }
                return configured;
            }
            if (role != null && optionalRoles.contains(role) && reason != Reason.SUBJECT_INVALID && reason != Reason.CLIENT_TIMEOUT) {
                return Action.DETACH_ROLE;
            }
            return Action.CANCEL_SCENE;
        }

        /**
         * Returns {@code true} if {@code markerInstruction} should release a {@link Action#HOLD_VISUAL_POSE}
         * visual corpse hold on {@code role}. Matches markers registered for {@code role} or {@code "*"}.
         */
        public boolean shouldReleaseVisualPose(String role, String markerInstruction) {
            if (markerInstruction == null || markerInstruction.isBlank() || visualReleaseMarkers.isEmpty()) {
                return false;
            }
            if (role != null) {
                Set<String> roleMarkers = visualReleaseMarkers.get(role);
                if (roleMarkers != null && roleMarkers.contains(markerInstruction)) return true;
            }
            Set<String> wildcard = visualReleaseMarkers.get("*");
            return wildcard != null && wildcard.contains(markerInstruction);
        }

        public Policy withRestoreSafePosition(boolean restore) {
            return new Policy(restore, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, actions, visualReleaseMarkers);
        }

        public Policy withTeleportThreshold(double blocks) {
            return new Policy(restoreSafePosition, blocks, clientStaleTimeoutTicks, optionalRoles, actions, visualReleaseMarkers);
        }

        public Policy withClientTimeout(int ticks) {
            return new Policy(restoreSafePosition, teleportThreshold, ticks, optionalRoles, actions, visualReleaseMarkers);
        }

        public Policy withOptionalRole(String role) {
            var next = new HashSet<>(optionalRoles);
            next.add(Objects.requireNonNull(role, "role"));
            return new Policy(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, next, actions, visualReleaseMarkers);
        }

        public Policy onReason(Reason reason, Action action) {
            var next = new EnumMap<Reason, Action>(Reason.class);
            next.putAll(actions);
            next.put(Objects.requireNonNull(reason, "reason"), Objects.requireNonNull(action, "action"));
            return new Policy(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, next, visualReleaseMarkers);
        }

        /**
         * Registers one or more timeline marker instructions (e.g. {@code "GAA_RagdollOnDead"}) that automatically
         * release a {@link Action#HOLD_VISUAL_POSE} hold on {@code role} (or {@code "*"} for any role).
         */
        public Policy withVisualReleaseMarkers(String role, String... markerInstructions) {
            Objects.requireNonNull(role, "role");
            if (markerInstructions == null || markerInstructions.length == 0) return this;
            var next = new java.util.LinkedHashMap<String, Set<String>>();
            visualReleaseMarkers.forEach((k, v) -> next.put(k, new HashSet<>(v)));
            var set = next.computeIfAbsent(role, ignored -> new HashSet<>());
            for (String m : markerInstructions) {
                if (m != null && !m.isBlank()) set.add(m);
            }
            return new Policy(restoreSafePosition, teleportThreshold, clientStaleTimeoutTicks, optionalRoles, actions, next);
        }

        /**
         * Convenience helper for finishers/executions: keeps real damage, death, and loot intact while
         * holding {@code role}'s client-side final pose on {@link Reason#DEATH} and {@link Reason#ENTITY_REMOVED}
         * until any of {@code releaseMarkers} fires (or until {@link SceneHandle#detachRole(String)} / scene end).
         */
        public Policy holdVisualPoseOnDeath(String role, String... releaseMarkers) {
            Objects.requireNonNull(role, "role");
            return onReason(Reason.DEATH, Action.HOLD_VISUAL_POSE)
                    .onReason(Reason.ENTITY_REMOVED, Action.HOLD_VISUAL_POSE)
                    .withVisualReleaseMarkers(role, releaseMarkers);
        }
    }

    public record Event(SceneHandle playback, Reason reason, String role, Entity entity,
                        Vec3 restoredPosition, boolean sceneCancelled) {}
}
