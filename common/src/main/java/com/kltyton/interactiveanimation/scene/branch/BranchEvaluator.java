package com.kltyton.interactiveanimation.scene.branch;

import com.kltyton.interactiveanimation.api.SceneBranch;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Deterministic rule evaluator for runtime conditional scene branching. */
public final class BranchEvaluator {
    public static final int MAX_BRANCH_DEPTH = 16;

    private BranchEvaluator() {}

    public static SceneBranch.Rule selectMarkerBranch(List<SceneBranch.Rule> rules, String marker,
                                                      SceneBranch.Context context,
                                                      Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (rules == null || rules.isEmpty() || marker == null) return null;
        for (SceneBranch.Rule rule : rules) {
            if (rule.trigger() != SceneBranch.Trigger.MARKER) continue;
            if (!marker.equals(rule.marker())) continue;
            if (matches(rule, context, conditions)) return rule;
        }
        return null;
    }

    public static SceneBranch.Rule selectWindowBranch(List<SceneBranch.Rule> rules, double seconds,
                                                      SceneBranch.Context context,
                                                      Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (rules == null || rules.isEmpty()) return null;
        for (SceneBranch.Rule rule : rules) {
            if (rule.trigger() != SceneBranch.Trigger.WINDOW) continue;
            if (seconds < rule.startSeconds() - 1e-5 || seconds > rule.endSeconds() + 1e-5) continue;
            if (matches(rule, context, conditions)) return rule;
        }
        return null;
    }

    public static SceneBranch.Rule selectEndBranch(List<SceneBranch.Rule> rules,
                                                   SceneBranch.Context context,
                                                   Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (rules == null || rules.isEmpty()) return null;
        for (SceneBranch.Rule rule : rules) {
            if (rule.trigger() != SceneBranch.Trigger.END) continue;
            if (matches(rule, context, conditions)) return rule;
        }
        return null;
    }

    private static boolean matches(SceneBranch.Rule rule, SceneBranch.Context context,
                                   Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (conditions == null) return false;
        Predicate<SceneBranch.Context> predicate = conditions.get(rule.conditionKey());
        return predicate != null && predicate.test(context);
    }
}
