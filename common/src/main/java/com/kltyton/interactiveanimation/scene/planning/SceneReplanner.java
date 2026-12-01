package com.kltyton.interactiveanimation.scene.planning;

import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneMatcher;
import com.kltyton.interactiveanimation.api.ScenePlanner;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Runtime scene re-evaluator that monitors environment changes and path blockages and triggers
 * seamless crossfade replanning to an alternative candidate scene (A12).
 */
public final class SceneReplanner {
    private final ScenePlanner.Plan plan;
    private double lastCheckSeconds = Double.NEGATIVE_INFINITY;
    private int replanCount;

    public SceneReplanner(ScenePlanner.Plan plan) {
        this.plan = plan == null ? ScenePlanner.Plan.DISABLED : plan;
    }

    public boolean enabled() {
        return plan.enabled() && replanCount < plan.maxReplans();
    }

    public int replanCount() {
        return replanCount;
    }

    public ScenePlanner.Plan plan() {
        return plan;
    }

    /** Evaluates whether a running scene should switch based on live world conditions. */
    public ScenePlanner.Decision evaluate(ServerLevel level, Entity actor, Entity target,
                                          SceneId currentScene, double sceneSeconds,
                                          boolean pathBlocked, boolean hazardAhead) {
        if (!enabled() || level == null || actor == null || target == null) return ScenePlanner.Decision.KEEP;
        boolean urgent = (pathBlocked && plan.replanOnBlockedPath()) || (hazardAhead && plan.replanOnHazard());
        if (!urgent && (sceneSeconds - lastCheckSeconds) < plan.replanIntervalSeconds()) {
            return ScenePlanner.Decision.KEEP;
        }
        lastCheckSeconds = sceneSeconds;

        List<SceneMatcher.Result> ranked = SceneMatcher.selectAll(
                SceneMatcher.captureContext(level, actor, target), plan.candidates());
        return decideFromRanking(currentScene, ranked, pathBlocked, hazardAhead);
    }

    /** Pure ranking evaluator for deterministic unit testing and runtime reuse. */
    public ScenePlanner.Decision decideFromRanking(SceneId currentScene, List<SceneMatcher.Result> ranked,
                                                   boolean pathBlocked, boolean hazardAhead) {
        if (!enabled() || ranked == null || ranked.isEmpty()) return ScenePlanner.Decision.KEEP;
        double currentScore = Double.NEGATIVE_INFINITY;
        for (SceneMatcher.Result r : ranked) {
            if (r.sceneId().equals(currentScene)) {
                currentScore = r.score();
                break;
            }
        }
        Optional<SceneMatcher.Result> bestAlt = ranked.stream()
                .filter(r -> !r.sceneId().equals(currentScene))
                .findFirst();
        if (bestAlt.isEmpty()) return ScenePlanner.Decision.KEEP;

        SceneMatcher.Result candidate = bestAlt.get();
        if (pathBlocked && plan.replanOnBlockedPath()) {
            replanCount++;
            return new ScenePlanner.Decision(true, candidate.sceneId(), currentScore,
                    candidate.score(), ScenePlanner.ReplanReason.PATH_BLOCKED);
        }
        if (hazardAhead && plan.replanOnHazard()) {
            replanCount++;
            return new ScenePlanner.Decision(true, candidate.sceneId(), currentScore,
                    candidate.score(), ScenePlanner.ReplanReason.HAZARD_AHEAD);
        }
        if (Double.isFinite(currentScore)) {
            if (candidate.score() >= currentScore + plan.switchScoreMargin()) {
                replanCount++;
                return new ScenePlanner.Decision(true, candidate.sceneId(), currentScore,
                        candidate.score(), ScenePlanner.ReplanReason.BETTER_FIT);
            }
        } else {
            // Current scene no longer satisfies its own match criteria -> switch immediately!
            replanCount++;
            return new ScenePlanner.Decision(true, candidate.sceneId(), 0.0,
                    candidate.score(), ScenePlanner.ReplanReason.ENVIRONMENT_CHANGED);
        }
        return ScenePlanner.Decision.KEEP;
    }
}
