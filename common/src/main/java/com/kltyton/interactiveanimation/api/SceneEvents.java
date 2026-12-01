package com.kltyton.interactiveanimation.api;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Authoritative server-side scene lifecycle event bus (A01/A02).
 * Fires structured, ordered events for transaction commits/rollbacks, keyframe markers, branches,
 * state-machine transitions, dynamic replans, hot-reload migrations, preemptions, and completion.
 */
public final class SceneEvents {
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private SceneEvents() {}

    public enum Type {
        TX_BEGIN,
        TX_COMMIT,
        TX_ROLLBACK,
        STARTED,
        MARKER_FIRED,
        SOUND_FIRED,
        PARTICLE_FIRED,
        BRANCHED,
        STATE_CHANGED,
        ROLE_MUTATED,
        PROP_MUTATED,
        RELOCATED,
        REPLANNED,
        MIGRATED,
        PREEMPTED,
        RECOVERED,
        FINISHED,
        CANCELLED
    }

    public record Event(Type type, UUID sessionId, SceneId sceneId, long serverTick,
                        double seconds, String detail, SceneHandle handle) {
        public Event {
            Objects.requireNonNull(type, "type");
            detail = detail == null ? "" : detail;
        }
    }

    @FunctionalInterface
    public interface Listener {
        void onSceneEvent(Event event);
    }

    public interface Subscription extends AutoCloseable {
        @Override
        void close();
    }

    public static Subscription subscribe(Listener listener) {
        Objects.requireNonNull(listener, "listener");
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    public static void emit(Event event) {
        if (event == null || LISTENERS.isEmpty()) return;
        for (Listener listener : LISTENERS) {
            try {
                listener.onSceneEvent(event);
            } catch (RuntimeException ignored) {
                // Isolate third-party listener failures from authoritative playback state.
            }
        }
    }

    public static void emit(Type type, SceneHandle handle, long serverTick, double seconds, String detail) {
        if (LISTENERS.isEmpty()) return;
        emit(new Event(type, handle == null ? null : handle.sessionId(),
                handle == null ? null : handle.sceneId(), serverTick, seconds, detail, handle));
    }

    public static int listenerCount() {
        return LISTENERS.size();
    }
}
