package com.kltyton.interactiveanimation.scene.branch;

import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Deterministic rule evaluator for runtime conditional scene branching (Java predicates + MoLang expressions). */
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
            if (matchesCondition(rule.conditionKey(), context, conditions)) return rule;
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
            if (matchesCondition(rule.conditionKey(), context, conditions)) return rule;
        }
        return null;
    }

    public static SceneBranch.Rule selectEndBranch(List<SceneBranch.Rule> rules,
                                                   SceneBranch.Context context,
                                                   Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (rules == null || rules.isEmpty()) return null;
        for (SceneBranch.Rule rule : rules) {
            if (rule.trigger() != SceneBranch.Trigger.END) continue;
            if (matchesCondition(rule.conditionKey(), context, conditions)) return rule;
        }
        return null;
    }

    /**
     * Evaluates a branch or FSM condition key: explicit Java predicate takes priority;
     * otherwise falls back to evaluating MoLang boolean expressions against {@code context.molang()}.
     */
    public static boolean matchesCondition(String conditionKey, SceneBranch.Context context,
                                           Map<String, Predicate<SceneBranch.Context>> conditions) {
        if (conditionKey == null || conditionKey.isBlank()) return true;
        if (conditions != null) {
            Predicate<SceneBranch.Context> predicate = conditions.get(conditionKey);
            if (predicate != null) return predicate.test(context);
        }
        if (MolangExpression.looksLikeExpression(conditionKey)) {
            try {
                String exprText = MolangExpression.stripMolangPrefix(conditionKey);
                MolangContext molangCtx = context != null ? context.molang() : MolangContext.EMPTY;
                return MolangExpression.parse(exprText).evaluateBool(molangCtx);
            } catch (RuntimeException ignored) {
                return false;
            }
        }
        return false;
    }
}
