package com.kltyton.interactiveanimation.scene.network;

/**
 * Deterministic TickRate, low-TPS, and per-scene local time-scale aware playback clock (A05).
 *
 * <p>Cleanly separates two orthogonal time axes:
 * <ol>
 *   <li><b>Host world clock</b>: {@code /tick rate}, {@code /tick freeze}, {@code /tick step}, and bounded low-TPS catchup.</li>
 *   <li><b>Scene local time scale</b>: per-scene or per-participant slow-motion, hitstop/pause ({@code 0.0}),
 *       or haste ({@code > 1.0}) that scales only this scene without mutating the host world clock.</li>
 * </ol>
 * Both axes compose multiplicatively into {@link #effectivePlaybackRate()} for smooth client interpolation.</p>
 */
public final class TickRateClock {
    public static final double NOMINAL_TICK_SECONDS = 0.05;
    public static final double MAX_LOW_TPS_STEP_SECONDS = 0.15;
    public static final double MAX_TIME_SCALE = 10.0;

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
    private double elapsedError;
    private double localTimeScale = 1.0;
    private float lastEffectiveRate = 1.0F;
    private long lastWallNanos = -1L;

    public TickRateClock(Mode mode, double initialSeconds) {
        this.mode = mode == null ? Mode.TICK_RATE_AWARE : mode;
        this.elapsedSeconds = Math.max(0.0, initialSeconds);
    }

    /** Validates an explicit caller-supplied local time scale ({@code >= 0.0}, finite). */
    public static double validateTimeScale(double scale) {
        if (!Double.isFinite(scale) || scale < 0.0) {
            throw new IllegalArgumentException("playbackRate/timeScale must be finite and >= 0.0, got " + scale);
        }
        return Math.min(MAX_TIME_SCALE, scale);
    }

    /** Sanitizes a dynamic provider output into {@code [0.0, MAX_TIME_SCALE]}, falling back to {@code 1.0}. */
    public static double sanitizeProviderScale(double scale) {
        if (!Double.isFinite(scale) || scale < 0.0) return 1.0;
        return Math.min(MAX_TIME_SCALE, scale);
    }

    public void setLocalTimeScale(double scale) {
        this.localTimeScale = validateTimeScale(scale);
    }

    public double localTimeScale() {
        return localTimeScale;
    }

    /**
     * Advances the clock by one server tick using the currently configured {@link #localTimeScale()}.
     *
     * @return the clamped delta seconds applied on this tick.
     */
    public double advance(float serverTickRate, boolean frozen, boolean stepping, long nowNanos) {
        return advance(serverTickRate, frozen, stepping, nowNanos, localTimeScale);
    }

    /**
     * Advances the clock by one tick given live TickRateManager state, wall-clock nanos, and a live
     * per-scene local time-scale multiplier ({@code 0.0} = paused/hitstop, {@code 1.0} = normal).
     *
     * @return the clamped delta seconds applied on this tick.
     */
    public double advance(float serverTickRate, boolean frozen, boolean stepping, long nowNanos, double timeScale) {
        double safeLocalScale = sanitizeProviderScale(timeScale);
        this.localTimeScale = safeLocalScale;

        float safeTickRate = Float.isFinite(serverTickRate) && serverTickRate > 0.1F ? serverTickRate : 20.0F;
        if (frozen && !stepping && mode != Mode.GAME_TICK) {
            lastEffectiveRate = 0.0F;
            lastWallNanos = nowNanos;
            return 0.0;
        }
        double logicalDelta = NOMINAL_TICK_SECONDS;
        float rateScale = Math.max(0.05F, Math.min(10.0F, safeTickRate / 20.0F));
        double hostDelta;
        float hostEffectiveRate;
        if (mode == Mode.GAME_TICK) {
            hostDelta = logicalDelta;
            hostEffectiveRate = 1.0F;
        } else if (mode == Mode.TICK_RATE_AWARE) {
            hostDelta = logicalDelta;
            hostEffectiveRate = frozen ? 0.0F : rateScale;
        } else {
            double wallDelta = lastWallNanos < 0L ? logicalDelta : Math.max(0.0, (nowNanos - lastWallNanos) / 1.0e9);
            double expectedTickWall = 1.0 / safeTickRate;
            double scaledWall = wallDelta * rateScale;
            // Only apply bounded catchup when server is genuinely lagging behind its configured tick rate.
            if (wallDelta > expectedTickWall * 1.25) {
                hostDelta = Math.min(MAX_LOW_TPS_STEP_SECONDS, Math.max(logicalDelta, scaledWall));
            } else {
                hostDelta = logicalDelta;
            }
            hostEffectiveRate = frozen ? 0.0F : rateScale;
        }
        lastWallNanos = nowNanos;
        double delta = hostDelta * safeLocalScale;
        lastEffectiveRate = (float) Math.max(0.0, Math.min(MAX_TIME_SCALE * 10.0, hostEffectiveRate * safeLocalScale));
        // Compensated summation keeps tick-aligned cues (e.g. 123 * 0.05 = 6.15) on their tick.
        if (delta > 0.0) {
            double corrected = delta - elapsedError;
            double next = elapsedSeconds + corrected;
            elapsedError = (next - elapsedSeconds) - corrected;
            elapsedSeconds = next;
        }
        return delta;
    }

    /**
     * Computes and records the live {@link #effectivePlaybackRate()} without advancing {@link #elapsedSeconds()}.
     * Used on initial start frames, branch start frames, and approach frames so clients receive the exact
     * effective playback rate from frame 0.
     */
    public float previewEffectiveRate(float serverTickRate, boolean frozen, boolean stepping, double timeScale) {
        double safeLocalScale = sanitizeProviderScale(timeScale);
        this.localTimeScale = safeLocalScale;
        float safeTickRate = Float.isFinite(serverTickRate) && serverTickRate > 0.1F ? serverTickRate : 20.0F;
        if (frozen && !stepping && mode != Mode.GAME_TICK) {
            lastEffectiveRate = 0.0F;
            return 0.0F;
        }
        float rateScale = Math.max(0.05F, Math.min(10.0F, safeTickRate / 20.0F));
        float hostEffectiveRate = mode == Mode.GAME_TICK ? 1.0F : (frozen ? 0.0F : rateScale);
        lastEffectiveRate = (float) Math.max(0.0, Math.min(MAX_TIME_SCALE * 10.0, hostEffectiveRate * safeLocalScale));
        return lastEffectiveRate;
    }

    public void reset(double newSeconds, long nowNanos) {
        this.elapsedSeconds = Math.max(0.0, newSeconds);
        this.elapsedError = 0.0;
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
