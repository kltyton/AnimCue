package com.kltyton.interactiveanimation.scene.network;

/**
 * Deterministic TickRate & low-TPS aware scene playback clock (A05).
 * Adapts smoothly to {@code /tick rate}, {@code /tick freeze}, {@code /tick step}, and server lag spikes
 * while capping catchup steps to prevent animation tunneling or spiral-of-death skips.
 */
public final class TickRateClock {
    public static final double NOMINAL_TICK_SECONDS = 0.05;
    public static final double MAX_LOW_TPS_STEP_SECONDS = 0.15;

    public enum Mode {
        /** Fixed 0.05s per game tick (strictly tied to Minecraft tick count). */
        GAME_TICK,
        /** Scales with /tick rate, pauses on /tick freeze (advancing on /tick step). */
        TICK_RATE_AWARE,
        /** Combines TickRate awareness with bounded real-time catchup when server TPS drops below target. */
        LOW_TPS_COMPENSATED
    }

    private final Mode mode;
    private double elapsedSeconds;
    private float lastEffectiveRate = 1.0F;
    private long lastWallNanos = -1L;

    public TickRateClock(Mode mode, double initialSeconds) {
        this.mode = mode == null ? Mode.TICK_RATE_AWARE : mode;
        this.elapsedSeconds = Math.max(0.0, initialSeconds);
    }

    /**
     * Advances the clock by one server tick given live TickRateManager state and wall-clock nanos.
     *
     * @return the clamped delta seconds applied on this tick.
     */
    public double advance(float serverTickRate, boolean frozen, boolean stepping, long nowNanos) {
        float safeTickRate = Float.isFinite(serverTickRate) && serverTickRate > 0.1F ? serverTickRate : 20.0F;
        if (frozen && !stepping && mode != Mode.GAME_TICK) {
            lastEffectiveRate = 0.0F;
            lastWallNanos = nowNanos;
            return 0.0;
        }
        double logicalDelta = NOMINAL_TICK_SECONDS;
        float rateScale = Math.max(0.05F, Math.min(10.0F, safeTickRate / 20.0F));
        double delta;
        if (mode == Mode.GAME_TICK) {
            delta = logicalDelta;
            lastEffectiveRate = 1.0F;
        } else if (mode == Mode.TICK_RATE_AWARE) {
            delta = logicalDelta;
            lastEffectiveRate = frozen ? 0.0F : rateScale;
        } else {
            double wallDelta = lastWallNanos < 0L ? logicalDelta : Math.max(0.0, (nowNanos - lastWallNanos) / 1.0e9);
            double expectedTickWall = 1.0 / safeTickRate;
            double scaledWall = wallDelta * rateScale;
            // Only apply bounded catchup when server is genuinely lagging behind its configured tick rate.
            if (wallDelta > expectedTickWall * 1.25) {
                delta = Math.min(MAX_LOW_TPS_STEP_SECONDS, Math.max(logicalDelta, scaledWall));
            } else {
                delta = logicalDelta;
            }
            lastEffectiveRate = frozen ? 0.0F : rateScale;
        }
        lastWallNanos = nowNanos;
        elapsedSeconds += delta;
        return delta;
    }

    public void reset(double newSeconds, long nowNanos) {
        this.elapsedSeconds = Math.max(0.0, newSeconds);
        this.lastWallNanos = nowNanos;
    }

    public double elapsedSeconds() {
        return elapsedSeconds;
    }

    public float effectivePlaybackRate() {
        return lastEffectiveRate;
    }

    public Mode mode() {
        return mode;
    }
}
