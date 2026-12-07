package com.kltyton.interactiveanimation.api.compat;

import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.Entity;

/**
 * Zero-reflection SPI for per-entity local time dilation (hitstop, combat slow-motion,
 * time-stop spells, frost/haste effects, bullet-time zones) without coupling AnimCue
 * or caller mods to any specific combat or magic mod.
 *
 * <p>Multiple independent providers compose multiplicatively for a single entity
 * (e.g., {@code 0.5x} frost × {@code 0.4x} hitstop = {@code 0.2x}; any {@code 0.0} pauses).
 * Helper factories such as {@link #forRole(String)} and {@link #forAllParticipants()}
 * plug directly into {@link com.kltyton.interactiveanimation.api.PlaybackOptions#timeScale(ToDoubleFunction)}
 * and remain active across {@link SceneHandle#branchTo}.</p>
 */
public final class TimeScaleRegistry {
    private static final CopyOnWriteArrayList<RegisteredProvider> PROVIDERS = new CopyOnWriteArrayList<>();

    private TimeScaleRegistry() {}

    @FunctionalInterface
    public interface Provider {
        /**
         * Resolves the local time-scale multiplier for {@code entity} ({@code 1.0} = neutral/normal,
         * {@code 0.0} = paused/hitstop, {@code (0, 1)} = slow motion, {@code > 1} = fast-forward).
         * Returning {@code Double.NaN}, negative, or non-finite values is treated as neutral ({@code 1.0}).
         */
        double resolveTimeScale(Entity entity);
    }

    private record RegisteredProvider(String providerId, int priority, Provider provider) {}

    public static void register(String providerId, int priority, Provider provider) {
        if (providerId == null || providerId.isBlank()) {
            throw new IllegalArgumentException("providerId must not be blank");
        }
        Objects.requireNonNull(provider, "provider");
        PROVIDERS.removeIf(entry -> entry.providerId().equals(providerId));
        PROVIDERS.add(new RegisteredProvider(providerId, priority, provider));
        PROVIDERS.sort(Comparator.comparingInt(RegisteredProvider::priority).reversed());
    }

    public static void unregister(String providerId) {
        if (providerId == null) return;
        PROVIDERS.removeIf(entry -> entry.providerId().equals(providerId));
    }

    public static int providerCount() {
        return PROVIDERS.size();
    }

    public static List<String> providerIds() {
        return PROVIDERS.stream().map(RegisteredProvider::providerId).toList();
    }

    public static void clear() {
        PROVIDERS.clear();
    }

    /**
     * Resolves the composed local time scale for {@code entity} across all registered providers.
     * Returns {@code 1.0} when {@code entity} is {@code null} or no providers modify it.
     */
    public static double resolve(Entity entity) {
        if (entity == null || PROVIDERS.isEmpty()) return 1.0;
        double combined = 1.0;
        for (RegisteredProvider entry : PROVIDERS) {
            try {
                double factor = entry.provider().resolveTimeScale(entity);
                if (!Double.isFinite(factor) || factor < 0.0) continue;
                if (factor <= 1.0e-6) return 0.0;
                combined *= Math.min(TickRateClock.MAX_TIME_SCALE, factor);
            } catch (RuntimeException ignored) {
                // Isolate third-party provider failures from authoritative playback state.
            }
        }
        return Math.max(0.0, Math.min(TickRateClock.MAX_TIME_SCALE, combined));
    }

    /**
     * Creates a reusable {@link SceneHandle} time-scale provider bound to a specific entity.
     */
    public static ToDoubleFunction<SceneHandle> forEntity(Entity entity) {
        return ignored -> resolve(entity);
    }

    /**
     * Creates a reusable {@link SceneHandle} time-scale provider that tracks whichever {@link Entity}
     * is bound to {@code roleName} on the running scene (preserved seamlessly across {@code branchTo}
     * and {@code replaceRole}).
     */
    public static ToDoubleFunction<SceneHandle> forRole(String roleName) {
        if (roleName == null || roleName.isBlank()) {
            throw new IllegalArgumentException("roleName must not be blank");
        }
        return scene -> {
            if (scene == null) return 1.0;
            Object bound = scene.binding(roleName);
            return bound instanceof Entity entity ? resolve(entity) : 1.0;
        };
    }

    /**
     * Creates a reusable {@link SceneHandle} time-scale provider that takes the minimum resolved scale
     * across the specified bound roles (preventing double-slowdown when multiple roles share one slow-mo source).
     */
    public static ToDoubleFunction<SceneHandle> forRoles(String... roleNames) {
        Objects.requireNonNull(roleNames, "roleNames");
        List<String> copy = List.of(roleNames);
        if (copy.isEmpty()) return ignored -> 1.0;
        return scene -> {
            if (scene == null) return 1.0;
            double slowest = Double.POSITIVE_INFINITY;
            for (String role : copy) {
                if (role == null || role.isBlank()) continue;
                Object bound = scene.binding(role);
                if (bound instanceof Entity entity) {
                    slowest = Math.min(slowest, resolve(entity));
                }
            }
            return Double.isFinite(slowest) ? slowest : 1.0;
        };
    }

    /**
     * Creates a reusable {@link SceneHandle} time-scale provider that takes the minimum resolved scale
     * across all entity participants currently bound to the scene.
     */
    public static ToDoubleFunction<SceneHandle> forAllParticipants() {
        return scene -> {
            if (scene == null) return 1.0;
            Set<String> roleNames = scene.roles();
            if (roleNames == null || roleNames.isEmpty()) return 1.0;
            double slowest = Double.POSITIVE_INFINITY;
            for (String role : roleNames) {
                Object bound = scene.binding(role);
                if (bound instanceof Entity entity) {
                    slowest = Math.min(slowest, resolve(entity));
                }
            }
            return Double.isFinite(slowest) ? slowest : 1.0;
        };
    }
}
