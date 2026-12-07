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
    private int lastAcceptedSequence = -1;
    private short lastOneWayMs;
    private double smoothedJitterSeconds;

    public ClientTimelineCompensator(double sceneLength, double compensationScale) {
        this(sceneLength, compensationScale, DEFAULT_MAX_EXTRAPOLATION);
    }

    public ClientTimelineCompensator(double sceneLength, double compensationScale, double maxExtrapolationSeconds) {
        this.sceneLength = Math.max(0.0, sceneLength);
        this.compensationScale = Math.max(0.0, Math.min(1.5, compensationScale));
        this.maxExtrapolationSeconds = Math.max(0.0, maxExtrapolationSeconds);
    }

    /**
     * Sequence-guarded ingestion of an authoritative server frame (A03/A05).
     * Rejects stale or out-of-order packets with {@code sequence > 0 && sequence <= lastAcceptedSequence}.
     */
    public boolean onAuthoritativeFrame(int sequence, double serverSeconds, boolean approaching,
                                        short oneWayLatencyMs, float rate) {
        if (initialized && sequence > 0 && lastAcceptedSequence > 0 && sequence <= lastAcceptedSequence) {
            return false;
        }
        if (sequence > 0) lastAcceptedSequence = sequence;
        return onAuthoritativeFrame(serverSeconds, approaching, oneWayLatencyMs, rate);
    }

    /**
     * Ingests an authoritative server frame timestamp and one-way latency estimate.
     * Supports {@code rate == 0.0f} when the server world is frozen via {@code /tick freeze}.
     *
     * @return {@code true} if a large drift triggered a hard clock snap (caller should capture residual for smoothing)
     */
    public boolean onAuthoritativeFrame(double serverSeconds, boolean approaching,
                                        short oneWayLatencyMs, float rate) {
        this.approaching = approaching;
        this.playbackRate = Float.isFinite(rate) && rate >= 0.0F ? rate : 1.0;
        this.ticksSinceLastPacket = 0;
        if (initialized) {
            double jitterDelta = Math.abs(oneWayLatencyMs - lastOneWayMs) / 1000.0;
            this.smoothedJitterSeconds += (jitterDelta - this.smoothedJitterSeconds) * 0.25;
        }
        this.lastOneWayMs = oneWayLatencyMs;
        double lead = (approaching || playbackRate <= 1.0e-4)
                ? 0.0 : (Math.max(0, oneWayLatencyMs) / 1000.0) * compensationScale * playbackRate;
        double clampedTarget = Math.min(sceneLength, Math.max(0.0, serverSeconds + lead));
        this.targetSeconds = clampedTarget;

        if (!initialized) {
            this.renderedSeconds = clampedTarget;
            this.initialized = true;
            return false;
        }
        // When paused/frozen (rate == 0.0, e.g. hitstop or /tick freeze + /tick step):
        // immediately reflect forward steps, hold steady if slightly ahead from shrinking latency lead
        // (preventing a backward twitch on slow-mo/hitstop entry), and snap only on large desyncs.
        double dynamicSnap = SNAP_THRESHOLD_SECONDS + Math.min(0.15, smoothedJitterSeconds);
        if (this.playbackRate <= 1.0e-4) {
            if (clampedTarget >= renderedSeconds) {
                this.renderedSeconds = clampedTarget;
                return false;
            }
            if ((renderedSeconds - clampedTarget) > dynamicSnap) {
                this.renderedSeconds = clampedTarget;
                return true;
            }
            return false;
        }
        double drift = targetSeconds - renderedSeconds;
        if (Math.abs(drift) > dynamicSnap) {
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
        if (playbackRate <= 1.0e-4) {
            return;
        }
        double drift = targetSeconds - renderedSeconds;
        double deadband = DEADBAND_SECONDS + Math.min(0.03, smoothedJitterSeconds * 0.5);
        double rateMultiplier = 1.0;
        if (Math.abs(drift) > deadband) {
            double adjust = Math.max(-MAX_RATE_ADJUST, Math.min(MAX_RATE_ADJUST, drift * PROPORTIONAL_GAIN));
            rateMultiplier = 1.0 + adjust;
        }
        // Keep renderedSeconds monotonic when playbackRate drops sharply (shrinking extrapolation horizon).
        double cap = Math.min(sceneLength, Math.max(renderedSeconds, targetSeconds + maxExtrapolationSeconds * playbackRate));
        double next = renderedSeconds + deltaSeconds * playbackRate * rateMultiplier;
        renderedSeconds = Math.max(renderedSeconds, Math.min(cap, next));
    }

    /** Samples sub-tick interpolated time for smooth high-FPS rendering between client ticks. */
    public double sampleSeconds(float partialTick) {
        if (!initialized) return 0.0;
        if (approaching || playbackRate <= 1.0e-4) return renderedSeconds;
        double extrapolated = renderedSeconds + (Math.max(0.0F, Math.min(1.0F, partialTick)) * 0.05) * playbackRate;
        double cap = Math.min(sceneLength, Math.max(renderedSeconds, targetSeconds + maxExtrapolationSeconds * playbackRate));
        return Math.max(renderedSeconds, Math.min(cap, extrapolated));
    }

    public void resetForBranch(double nextSceneLength, double startSeconds) {
        this.sceneLength = Math.max(0.0, nextSceneLength);
        this.renderedSeconds = Math.max(0.0, Math.min(this.sceneLength, startSeconds));
        this.targetSeconds = this.renderedSeconds;
        this.ticksSinceLastPacket = 0;
        this.initialized = true;
    }

    public int lastAcceptedSequence() { return lastAcceptedSequence; }
    public double playbackRate() { return playbackRate; }
    public double smoothedJitterSeconds() { return smoothedJitterSeconds; }

    public double renderedSeconds() { return renderedSeconds; }
    public double targetSeconds() { return targetSeconds; }
    public double maxExtrapolationSeconds() { return maxExtrapolationSeconds; }
    public int ticksSinceLastPacket() { return ticksSinceLastPacket; }
    public boolean isStale(int timeoutTicks) { return initialized && ticksSinceLastPacket >= timeoutTicks; }
}
