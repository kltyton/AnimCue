package com.kltyton.interactiveanimation.api;

import java.util.Locale;
import java.util.Objects;

/**
 * Cross-scene priority and preemption policy for resolving overlapping entity bindings.
 * Higher-priority scenes (e.g. boss finishers or critical cutscenes) can cleanly preempt
 * lower-priority ambient or standard combat interactions without throwing binding conflicts.
 */
public final class ScenePriority {
    public static final int BACKGROUND = 0;
    public static final int NORMAL = 10;
    public static final int COMBAT = 50;
    public static final int FINISHER = 100;
    public static final int CRITICAL = 200;

    private ScenePriority() {}

    public enum InterruptPolicy {
        /** Reject the incoming scene if any bound entity already belongs to an active scene (0.2.0 default). */
        REJECT,
        /** Preempt conflicting active scenes whose priority is strictly lower than this scene's priority. */
        PREEMPT_LOWER,
        /** Preempt conflicting active scenes whose priority is lower than or equal to this scene's priority. */
        PREEMPT_EQUAL_OR_LOWER;

        public static InterruptPolicy parse(String name) {
            if (name == null || name.isBlank()) return REJECT;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Config(int priority, InterruptPolicy policy) {
        public static final Config DEFAULT = new Config(NORMAL, InterruptPolicy.REJECT);

        public Config {
            Objects.requireNonNull(policy, "policy");
        }

        public static Config of(int priority, InterruptPolicy policy) {
            return new Config(priority, policy);
        }

        public static Config preemptLower(int priority) {
            return new Config(priority, InterruptPolicy.PREEMPT_LOWER);
        }

        public static Config preemptEqualOrLower(int priority) {
            return new Config(priority, InterruptPolicy.PREEMPT_EQUAL_OR_LOWER);
        }

        public boolean canPreempt(int existingPriority) {
            return switch (policy) {
                case REJECT -> false;
                case PREEMPT_LOWER -> priority > existingPriority;
                case PREEMPT_EQUAL_OR_LOWER -> priority >= existingPriority;
            };
        }
    }
}
