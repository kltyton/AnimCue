package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.api.compat.ExternalPoseBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.TimeScaleRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import net.minecraft.world.entity.Entity;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Loader-agnostic, zero-reflection cross-version capability system (C16).
 *
 * <p>Provides a uniform, type-safe capability discovery mechanism across Fabric 1.20.1–26.2,
 * Forge 1.20.1, and NeoForge 1.21.1–26.2 without coupling consumers to loader-specific
 * {@code LazyOptional} or {@code EntityCapability} APIs.</p>
 */
public final class SceneCapabilities {
    private static final Map<Token<?, ?>, CopyOnWriteArrayList<RegisteredProvider<?, ?>>> REGISTRY =
            new ConcurrentHashMap<>();

    /** Built-in capability token for reading diagnostics snapshots. */
    public static final Token<Void, SceneDiagnostics.Snapshot> DIAGNOSTICS =
            token("interactive_animation:diagnostics", Void.class, SceneDiagnostics.Snapshot.class);

    /** Built-in capability token for querying external final poses on an entity (A22/C12). */
    public static final Token<Object, ExternalPoseBridgeRegistry.ExternalPose> EXTERNAL_POSE =
            token("interactive_animation:external_pose", Object.class, ExternalPoseBridgeRegistry.ExternalPose.class);

    /** Built-in capability token for querying moving reference frames (A13/C04). */
    public static final Token<Object, WorldFrameRegistry.ReferenceFrame> WORLD_FRAME =
            token("interactive_animation:world_frame", Object.class, WorldFrameRegistry.ReferenceFrame.class);

    /** Built-in capability token for querying per-entity local time scale (A05/C05). */
    public static final Token<Void, Double> TIME_SCALE =
            token("interactive_animation:time_scale", Void.class, Double.class);

    private SceneCapabilities() {}

    /** Strongly typed capability identifier. */
    public record Token<C, T>(String id, Class<C> contextType, Class<T> valueType) {
        public Token {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Capability id must not be blank");
            Objects.requireNonNull(contextType, "contextType");
            Objects.requireNonNull(valueType, "valueType");
        }
    }

    @FunctionalInterface
    public interface Provider<C, T> {
        /** Resolves the capability for {@code target} given {@code context}, or returns {@code null}. */
        T query(Object target, C context);
    }

    private record RegisteredProvider<C, T>(String providerId, int priority, Provider<C, T> provider) {}

    public static <C, T> Token<C, T> token(String id, Class<C> contextType, Class<T> valueType) {
        return new Token<>(id, contextType, valueType);
    }

    public static <C, T> void register(Token<C, T> token, String providerId, int priority, Provider<C, T> provider) {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(providerId, "providerId");
        Objects.requireNonNull(provider, "provider");
        var list = REGISTRY.computeIfAbsent(token, ignored -> new CopyOnWriteArrayList<>());
        list.removeIf(e -> e.providerId().equals(providerId));
        list.add(new RegisteredProvider<>(providerId, priority, provider));
        list.sort(Comparator.comparingInt(RegisteredProvider<?, ?>::priority).reversed());
    }

    public static void unregister(Token<?, ?> token, String providerId) {
        if (token == null || providerId == null) return;
        var list = REGISTRY.get(token);
        if (list != null) list.removeIf(e -> e.providerId().equals(providerId));
    }

    @SuppressWarnings("unchecked")
    public static <C, T> Optional<T> query(Token<C, T> token, Object target, C context) {
        if (token == null) return Optional.empty();
        var list = REGISTRY.get(token);
        if (list != null) {
            for (RegisteredProvider<?, ?> entry : list) {
                try {
                    T result = ((Provider<C, T>) entry.provider()).query(target, context);
                    if (result != null) return Optional.of(result);
                } catch (RuntimeException ignored) {
                    // Defensive isolation against third-party provider failures.
                }
            }
        }
        // Built-in default resolutions
        if (token == DIAGNOSTICS) {
            return Optional.of((T) SceneDiagnostics.snapshot());
        }
        if (token == TIME_SCALE && target instanceof Entity entity) {
            return Optional.of((T) Double.valueOf(TimeScaleRegistry.resolve(entity)));
        }
        return Optional.empty();
    }

    public static int providerCount(Token<?, ?> token) {
        var list = REGISTRY.get(token);
        return list == null ? 0 : list.size();
    }

    public static List<String> providerIds(Token<?, ?> token) {
        var list = REGISTRY.get(token);
        if (list == null) return List.of();
        return list.stream().map(RegisteredProvider::providerId).toList();
    }

    public static void clear() {
        REGISTRY.clear();
    }
}
