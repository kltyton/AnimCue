package com.kltyton.interactiveanimation.api;

import java.util.List;
import java.util.Objects;

/**
 * Automatic scene selection & runtime dynamic replanning configuration (A12).
 * Allows a running scene to re-evaluate candidate scenes mid-flight when obstacles, cliffs,
 * hazards, or relative target geometry change and seamlessly crossfade to an adapted scene.
 */
public final class ScenePlanner {
    private ScenePlanner() {}

    public enum ReplanReason {
        NONE,
        INITIAL_SELECT,
        PATH_BLOCKED,
        HAZARD_AHEAD,
        BETTER_FIT,
        ENVIRONMENT_CHANGED
    }

    public record Plan(List<SceneMatcher.Candidate> candidates, double replanIntervalSeconds,
                       double switchScoreMargin, double crossfadeSeconds, int maxReplans,
                       boolean replanOnBlockedPath, boolean replanOnHazard) {
        public static final Plan DISABLED = new Plan(List.of(), 0.25, 15.0, 0.15, 0, false, false);

        public Plan {
            candidates = List.copyOf(candidates == null ? List.of() : candidates);
            if (!Double.isFinite(replanIntervalSeconds) || replanIntervalSeconds <= 0.0) replanIntervalSeconds = 0.25;
            if (!Double.isFinite(switchScoreMargin) || switchScoreMargin < 0.0) switchScoreMargin = 10.0;
            if (!Double.isFinite(crossfadeSeconds) || crossfadeSeconds < 0.0) crossfadeSeconds = 0.15;
            maxReplans = Math.max(0, maxReplans);
        }

        public boolean enabled() {
            return !candidates.isEmpty() && maxReplans > 0;
        }
    }

    public record Decision(boolean shouldSwitch, SceneId targetScene, double currentScore,
                           double candidateScore, ReplanReason reason) {
        public static final Decision KEEP = new Decision(false, null, 0.0, 0.0, ReplanReason.NONE);

        public Decision {
            reason = Objects.requireNonNullElse(reason, ReplanReason.NONE);
        }
    }
}
