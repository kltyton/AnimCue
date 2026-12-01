package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.playback.ServerScenes;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class InteractiveScenes {
    private InteractiveScenes() {}

    /** Load the same mod-owned asset on the server that the client reads from its animation resources. */
    public static void register(Class<?> resourceOwner, String animationFile) {
        SceneAssets.registerPackagedFile(resourceOwner, animationFile);
    }

    /** Hot-reloads a previously registered packaged animation file and safely migrates active scenes (A19). */
    public static void reload(Class<?> resourceOwner, String animationFile) {
        SceneAssets.reloadPackagedFile(resourceOwner, animationFile);
    }

    public static SceneHandle play(SceneSubject subject, SceneId scene, Object... participants) {
        return play(subject, scene, Bindings.ordered(participants), PlaybackOptions.DEFAULT);
    }

    public static SceneHandle play(SceneSubject subject, SceneId scene, Bindings bindings, PlaybackOptions options) {
        return ServerScenes.play(subject, scene, bindings, options);
    }

    /**
     * Atomically validates, reserves, preempts if allowed, and launches a server scene (A01).
     * Never leaks leases or disrupts existing scenes on failure; returns an explicit {@link SceneTransaction.Receipt}.
     */
    public static SceneTransaction.Receipt tryPlay(SceneSubject subject, SceneId scene, Bindings bindings,
                                                   PlaybackOptions options) {
        return ServerScenes.playTransactional(subject, scene, bindings, options);
    }

    /**
     * Launches a composite multi-scene graph (sequence, parallel layered scenes, or nested parent/child) (A17).
     */
    public static SceneComposition.Handle playComposite(SceneSubject subject, SceneComposition.Plan plan,
                                                        Bindings bindings, PlaybackOptions options) {
        return ServerScenes.playComposite(subject, plan, bindings, options);
    }

    /**
     * Dynamically matches the best scene from {@code candidates} for {@code (actor, target)}
     * and plays it immediately if a match exists.
     */
    public static Optional<SceneHandle> playMatched(SceneSubject subject, Entity actor, Entity target,
                                                    List<SceneMatcher.Candidate> candidates,
                                                    Bindings bindings, PlaybackOptions options) {
        if (!(subject.level() instanceof ServerLevel level)) {
            throw new IllegalStateException("playMatched must run on a ServerLevel");
        }
        Optional<SceneMatcher.Result> matched = SceneMatcher.select(level, actor, target, candidates);
        if (matched.isEmpty()) return Optional.empty();
        return Optional.of(play(subject, matched.get().sceneId(), bindings, options));
    }

    /** Explicitly rejects a client-side predicted scene so the client smoothly rolls back. */
    public static void rejectPrediction(ServerPlayer player, UUID predictionId) {
        ServerScenes.rejectPrediction(player, predictionId);
    }

    /** Returns an immutable snapshot of live performance and reliability metrics (C15). */
    public static SceneDiagnostics.Snapshot diagnostics() {
        return SceneDiagnostics.snapshot();
    }
}
