package com.kltyton.interactiveanimation.client.compat.sbm;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.ActiveActorRenderContext;
import com.kltyton.interactiveanimation.platform.PlatformMods;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Classloading-safe orchestrator for optional SimpleBedrockModel (v1 legacy, v1 common, and v2) pose composition.
 */
public final class SbmPoseSession {
    private static final Runnable NOOP = () -> {};
    private static final Map<Object, ActiveEntry> ACTIVE = new IdentityHashMap<>();
    private static volatile Boolean v1LegacyAvailable;
    private static volatile Boolean v1CommonAvailable;
    private static volatile Boolean v2Available;

    private SbmPoseSession() {}

    public static void enterV1Legacy(Object model) {
        enter(model, Kind.V1_LEGACY);
    }

    public static void enterV1Common(Object model) {
        enter(model, Kind.V1_COMMON);
    }

    public static void enterV2(Object model) {
        enter(model, Kind.V2);
    }

    public static void exit(Object model) {
        if (model == null) return;
        ActiveEntry entry = ACTIVE.get(model);
        if (entry == null) return;
        if (--entry.depth <= 0) {
            ACTIVE.remove(model);
            entry.restore();
        }
    }

    public static Runnable applyNow(ClientActor actor, Object model) {
        if (actor == null || model == null || actor.bones().isEmpty() || !PlatformMods.isLoaded("simplebedrockmodel")) {
            return NOOP;
        }
        for (Kind kind : Kind.values()) {
            Runnable restore = applyKind(actor, model, kind);
            if (restore != null) return restore;
        }
        return NOOP;
    }

    private static void enter(Object model, Kind kind) {
        if (model == null || !PlatformMods.isLoaded("simplebedrockmodel")) return;
        ActiveEntry existing = ACTIVE.get(model);
        if (existing != null) {
            existing.depth++;
            return;
        }
        ClientActor actor = ActiveActorRenderContext.current();
        if (actor == null || actor.bones().isEmpty()) return;
        Runnable restore = applyKind(actor, model, kind);
        if (restore == null) return;
        ActiveEntry entry = new ActiveEntry(restore);
        ACTIVE.put(model, entry);
        ActiveActorRenderContext.restoreAfterDraw(() -> {
            if (ACTIVE.get(model) == entry) {
                ACTIVE.remove(model);
                entry.restore();
            }
        });
    }

    private static Runnable applyKind(ClientActor actor, Object model, Kind kind) {
        Boolean available = isAvailable(kind);
        if (Boolean.FALSE.equals(available)) return null;
        try {
            Runnable restore = switch (kind) {
                case V1_LEGACY -> SbmV1LegacyPoseBridge.apply(actor, model);
                case V1_COMMON -> SbmV1CommonPoseBridge.apply(actor, model);
                case V2 -> SbmV2PoseBridge.apply(actor, model);
            };
            markAvailable(kind, true);
            return restore;
        } catch (LinkageError unavailable) {
            markAvailable(kind, false);
            return null;
        }
    }

    private static Boolean isAvailable(Kind kind) {
        return switch (kind) {
            case V1_LEGACY -> v1LegacyAvailable;
            case V1_COMMON -> v1CommonAvailable;
            case V2 -> v2Available;
        };
    }

    private static void markAvailable(Kind kind, boolean available) {
        switch (kind) {
            case V1_LEGACY -> v1LegacyAvailable = available;
            case V1_COMMON -> v1CommonAvailable = available;
            case V2 -> v2Available = available;
        }
    }

    private enum Kind {
        V1_LEGACY,
        V1_COMMON,
        V2
    }

    private static final class ActiveEntry {
        int depth = 1;
        private final Runnable restore;
        private boolean restored;

        ActiveEntry(Runnable restore) {
            this.restore = restore;
        }

        void restore() {
            if (restored) return;
            restored = true;
            restore.run();
        }
    }
}
