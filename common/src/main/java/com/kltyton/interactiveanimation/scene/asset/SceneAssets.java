package com.kltyton.interactiveanimation.scene.asset;

import com.kltyton.interactiveanimation.api.SceneId;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.server.packs.resources.ResourceManager;

public final class SceneAssets {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    public static final List<String> DIRECTORIES = List.of("geckolib/animations", "player_animations", "animations");
    private static final List<Consumer<Map<SceneId, SceneDefinition>>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Map<SceneId, SceneDefinition> packaged = Map.of();

    private SceneAssets() {}

    public static synchronized void registerPackagedFile(Class<?> owner, String file) {
        String path = "/assets/" + file.replace(':', '/');
        try (InputStream input = owner.getResourceAsStream(path)) {
            if (input == null) throw new IllegalArgumentException("Missing packaged scene " + path);
            var next = new HashMap<>(packaged);
            SceneReader.read(file, new InputStreamReader(input, StandardCharsets.UTF_8)).forEach((id, value) -> {
                if (next.putIfAbsent(id, value) != null) throw new IllegalArgumentException("Duplicate scene " + id);
            });
            packaged = Map.copyOf(next);
        } catch (IOException error) {
            throw new IllegalStateException("Could not read packaged scene " + path, error);
        }
    }

    /**
     * Hot-reloads a packaged scene file on the server and notifies listeners so active scenes
     * can safely migrate in place (A19/C06).
     */
    public static synchronized void reloadPackagedFile(Class<?> owner, String file) {
        String path = "/assets/" + file.replace(':', '/');
        try (InputStream input = owner.getResourceAsStream(path)) {
            if (input == null) throw new IllegalArgumentException("Missing packaged scene " + path);
            var next = new HashMap<>(packaged);
            next.keySet().removeIf(id -> id.file().equals(file));
            next.putAll(SceneReader.read(file, new InputStreamReader(input, StandardCharsets.UTF_8)));
            Map<SceneId, SceneDefinition> snapshot = Map.copyOf(next);
            packaged = snapshot;
            notifyReloadListeners(snapshot);
        } catch (IOException error) {
            throw new IllegalStateException("Could not reload packaged scene " + path, error);
        }
    }

    /** Registers a callback invoked whenever server-side scene definitions are hot-reloaded. */
    public static void addReloadListener(Consumer<Map<SceneId, SceneDefinition>> listener) {
        Objects.requireNonNull(listener, "listener");
        if (!RELOAD_LISTENERS.contains(listener)) {
            RELOAD_LISTENERS.add(listener);
        }
    }

    /** Replaces or updates packaged definitions from an external server ResourceManager reload. */
    public static synchronized void applyServerDefinitions(Map<SceneId, SceneDefinition> updated) {
        if (updated == null || updated.isEmpty()) return;
        var next = new HashMap<>(packaged);
        next.putAll(updated);
        Map<SceneId, SceneDefinition> snapshot = Map.copyOf(next);
        packaged = snapshot;
        notifyReloadListeners(snapshot);
    }

    private static void notifyReloadListeners(Map<SceneId, SceneDefinition> snapshot) {
        for (var listener : RELOAD_LISTENERS) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException error) {
                LOGGER.error("Scene reload listener failed", error);
            }
        }
    }

    public static SceneDefinition server(SceneId id) {
        SceneDefinition scene = packaged.get(id);
        if (scene == null) throw new IllegalArgumentException("Unregistered server scene " + id);
        return scene;
    }

    public static Map<SceneId, SceneDefinition> packagedSnapshot() {
        return packaged;
    }

    public static Map<SceneId, SceneDefinition> client(ResourceManager resources) {
        var scenes = new HashMap<SceneId, SceneDefinition>();
        for (String directory : DIRECTORIES) {
            resources.listResources(directory, id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
                try (var reader = resource.openAsReader()) {
                    scenes.putAll(SceneReader.read(id.toString(), reader));
                } catch (IOException | IllegalArgumentException error) {
                    LOGGER.error("Could not load interaction animation {}", id, error);
                }
            });
        }
        return Map.copyOf(scenes);
    }
}
