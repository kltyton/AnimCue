package com.kltyton.interactiveanimation.client.network;

/**
 * Adaptive client-side timeline clock with Phase-Locked Loop (PLL) latency compensation.
 * Eliminates packet-jitter freezes and aligns multiplayer animation playback with server RTT.
 */
public final class ClientTimelineCompensator {
    private static final double DEADBAND_SECONDS = 0.015;
    private static final double SNAP_THRESHOLD_SECONDS = 0.25;
    private static final double MAX_RATE_ADJUST = 0.25;
    private static final double PROPORTIONAL_GAIN = 2.5;
    private static final double DEFAULT_MAX_EXTRAPOLATION = 0.15;

    private final double compensationScale;
    private final double maxExtrapolationSeconds;
    private double sceneLength;
    private double renderedSeconds;
    private double targetSeconds;
    private double playbackRate = 1.0;
    private boolean initialized;
    private boolean approaching;
    private int ticksSinceLastPacket;

    public ClientTimelineCompensator(double sceneLength, double compensationScale) {
        this(sceneLength, compensationScale, DEFAULT_MAX_EXTRAPOLATION);
    }

    public ClientTimelineCompensator(double sceneLength, double compensationScale, double maxExtrapolationSeconds) {
        this.sceneLength = Math.max(0.0, sceneLength);
        this.compensationScale = Math.max(0.0, Math.min(1.5, compensationScale));
        this.maxExtrapolationSeconds = Math.max(0.0, maxExtrapolationSeconds);
    }

    /**
     * Ingests an authoritative server frame timestamp and one-way latency estimate.
     *
     * @return {@code true} if a large drift triggered a hard clock snap (caller should capture residual for smoothing)
     */
    public boolean onAuthoritativeFrame(double serverSeconds, boolean approaching,
                                        short oneWayLatencyMs, float rate) {
        this.approaching = approaching;
        this.playbackRate = Float.isFinite(rate) && rate > 0.0F ? rate : 1.0;
        this.ticksSinceLastPacket = 0;
        double lead = approaching ? 0.0 : (Math.max(0, oneWayLatencyMs) / 1000.0) * compensationScale;
        double clampedTarget = Math.min(sceneLength, Math.max(0.0, serverSeconds + lead));
        this.targetSeconds = clampedTarget;

        if (!initialized) {
            this.renderedSeconds = clampedTarget;
            this.initialized = true;
            return false;
        }
        double drift = targetSeconds - renderedSeconds;
        if (Math.abs(drift) > SNAP_THRESHOLD_SECONDS) {
            renderedSeconds = targetSeconds;
            return true;
        }
        return false;
    }

    /** Advances the smooth client clock by one client tick (typically 0.05s). */
    public void advanceTick(double deltaSeconds) {
        ticksSinceLastPacket++;
        if (!initialized || deltaSeconds <= 0.0) return;
        if (approaching) {
            renderedSeconds = targetSeconds;
            return;
        }
        double drift = targetSeconds - renderedSeconds;
        double rateMultiplier = 1.0;
        if (Math.abs(drift) > DEADBAND_SECONDS) {
            double adjust = Math.max(-MAX_RATE_ADJUST, Math.min(MAX_RATE_ADJUST, drift * PROPORTIONAL_GAIN));
            rateMultiplier = 1.0 + adjust;
        }
        double maxAllowed = Math.min(sceneLength, targetSeconds + maxExtrapolationSeconds);
        double next = renderedSeconds + deltaSeconds * playbackRate * rateMultiplier;
        renderedSeconds = Math.max(0.0, Math.min(maxAllowed, next));
    }

    /** Samples sub-tick interpolated time for smooth high-FPS rendering between client ticks. */
    public double sampleSeconds(float partialTick) {
        if (!initialized) return 0.0;
        if (approaching) return renderedSeconds;
        double extrapolated = renderedSeconds + (Math.max(0.0F, Math.min(1.0F, partialTick)) * 0.05) * playbackRate;
        double maxAllowed = Math.min(sceneLength, targetSeconds + maxExtrapolationSeconds);
        return Math.max(0.0, Math.min(maxAllowed, extrapolated));
    }

    public void resetForBranch(double nextSceneLength, double startSeconds) {
        this.sceneLength = Math.max(0.0, nextSceneLength);
        this.renderedSeconds = Math.max(0.0, Math.min(this.sceneLength, startSeconds));
        this.targetSeconds = this.renderedSeconds;
        this.ticksSinceLastPacket = 0;
        this.initialized = true;
    }

    public double renderedSeconds() { return renderedSeconds; }
    public double targetSeconds() { return targetSeconds; }
    public double maxExtrapolationSeconds() { return maxExtrapolationSeconds; }
    public int ticksSinceLastPacket() { return ticksSinceLastPacket; }
    public boolean isStale(int timeoutTicks) { return initialized && ticksSinceLastPacket >= timeoutTicks; }
}
