package com.kltyton.interactiveanimation.client.network;

/**
 * Adaptive client-side timeline clock with C0-continuous render-frame interpolation and
 * Phase-Locked Loop (PLL) latency compensation.
 *
 * <p>Each client tick defines a closed render interval {@code [prevRenderedSeconds, renderedSeconds]}
 * matching Minecraft's native {@code xo -> x} tick interpolation model so {@link #sampleSeconds(float)}
 * is provably continuous across every render frame and 20 Hz tick boundary — immune to mid-tick packet
 * arrivals, {@code DeltaFrameCodec} stationary-pose suppression, and server/client thread phase jitter.</p>
 */
public final class ClientTimelineCompensator {
    private static final double DEADBAND_SECONDS = 0.06;
    private static final double SNAP_THRESHOLD_SECONDS = 0.25;
    private static final double MAX_RATE_ADJUST = 0.20;
    private static final double PROPORTIONAL_GAIN = 1.5;
    public static final double DEFAULT_MAX_EXTRAPOLATION = 0.30;

    private final double compensationScale;
    private final double maxExtrapolationSeconds;
    private final boolean holdInitialTick;
    private double sceneLength;
    private double prevRenderedSeconds;
    private double renderedSeconds;
    private double expectedTargetSeconds;
    private double lastAuthoritativeSeconds;
    private double playbackRate = 1.0;
    private boolean initialized;
    private boolean pendingInitialHold;
    private boolean receivedFrameThisTick;
    private boolean approaching;
    private int ticksSinceLastPacket;
    private int lastAcceptedSequence = -1;
    private short lastOneWayMs;
    private double smoothedJitterSeconds;

    public ClientTimelineCompensator(double sceneLength, double compensationScale) {
        this(sceneLength, compensationScale, DEFAULT_MAX_EXTRAPOLATION, false);
    }

    public ClientTimelineCompensator(double sceneLength, double compensationScale, double maxExtrapolationSeconds) {
        this(sceneLength, compensationScale, maxExtrapolationSeconds, false);
    }

    /**
     * @param holdInitialTick when {@code true}, holds the first client tick at the initial frame timestamp
     *                        so subsequent render intervals {@code [t_{k-1}, t_k]} fall strictly inside
     *                        authoritative {@link PoseHistoryBuffer} samples on singleplayer/LAN connections.
     */
    public ClientTimelineCompensator(double sceneLength, double compensationScale,
                                     double maxExtrapolationSeconds, boolean holdInitialTick) {
        this.sceneLength = Math.max(0.0, sceneLength);
        this.compensationScale = Math.max(0.0, Math.min(1.5, compensationScale));
        this.maxExtrapolationSeconds = Math.max(0.0, maxExtrapolationSeconds);
        this.holdInitialTick = holdInitialTick;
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
     * Supports {@code rate == 0.0f} when paused/frozen via hitstop or {@code /tick freeze}.
     *
     * @return {@code true} if a large drift triggered a hard clock snap (caller should capture residual for smoothing)
     */
    public boolean onAuthoritativeFrame(double serverSeconds, boolean approaching,
                                        short oneWayLatencyMs, float rate) {
        this.approaching = approaching;
        this.playbackRate = Float.isFinite(rate) && rate >= 0.0F ? rate : 1.0;
        this.ticksSinceLastPacket = 0;
        this.receivedFrameThisTick = true;
        if (initialized) {
            double jitterDelta = Math.abs(oneWayLatencyMs - lastOneWayMs) / 1000.0;
            this.smoothedJitterSeconds += (jitterDelta - this.smoothedJitterSeconds) * 0.25;
        }
        this.lastOneWayMs = oneWayLatencyMs;
        double lead = (approaching || playbackRate <= 1.0e-4)
                ? 0.0 : (Math.max(0, oneWayLatencyMs) / 1000.0) * compensationScale * playbackRate;
        double clampedTarget = Math.min(sceneLength, Math.max(0.0, serverSeconds + lead));
        this.lastAuthoritativeSeconds = clampedTarget;
        this.expectedTargetSeconds = clampedTarget;

        if (!initialized) {
            this.prevRenderedSeconds = clampedTarget;
            this.renderedSeconds = clampedTarget;
            this.pendingInitialHold = holdInitialTick;
            this.initialized = true;
            return false;
        }
        // When paused/frozen (rate == 0.0, e.g. hitstop or /tick freeze + /tick step):
        // immediately reflect forward steps, hold steady if slightly ahead from shrinking latency lead
        // (preventing a backward twitch on slow-mo/hitstop entry), and snap only on large desyncs.
        double dynamicSnap = SNAP_THRESHOLD_SECONDS + Math.min(0.15, smoothedJitterSeconds);
        if (this.playbackRate <= 1.0e-4) {
            if (clampedTarget >= renderedSeconds) {
                this.prevRenderedSeconds = clampedTarget;
                this.renderedSeconds = clampedTarget;
                return false;
            }
            if ((renderedSeconds - clampedTarget) > dynamicSnap) {
                this.prevRenderedSeconds = clampedTarget;
                this.renderedSeconds = clampedTarget;
                return true;
            }
            this.prevRenderedSeconds = this.renderedSeconds;
            return false;
        }
        double drift = clampedTarget - renderedSeconds;
        if (Math.abs(drift) > dynamicSnap) {
            this.prevRenderedSeconds = clampedTarget;
            this.renderedSeconds = clampedTarget;
            return true;
        }
        return false;
    }

    /** Advances the smooth client clock by one client tick (typically 0.05s). */
    public void advanceTick(double deltaSeconds) {
        ticksSinceLastPacket++;
        if (!initialized || deltaSeconds <= 0.0) return;
        boolean hadPacket = receivedFrameThisTick;
        receivedFrameThisTick = false;

        if (pendingInitialHold) {
            pendingInitialHold = false;
            prevRenderedSeconds = renderedSeconds;
            return;
        }
        if (approaching) {
            prevRenderedSeconds = expectedTargetSeconds;
            renderedSeconds = expectedTargetSeconds;
            return;
        }
        if (playbackRate <= 1.0e-4) {
            prevRenderedSeconds = renderedSeconds;
            return;
        }

        double nominalStep = deltaSeconds * playbackRate;
        double cap = Math.min(sceneLength,
                Math.max(renderedSeconds, lastAuthoritativeSeconds + maxExtrapolationSeconds * playbackRate));
        if (!hadPacket) {
            // Between packets (including DeltaFrameCodec stationary-root suppression), advance the
            // expected server clock at its known playback rate so the PLL does not falsely brake.
            expectedTargetSeconds = Math.min(cap, expectedTargetSeconds + nominalStep);
        }

        double predictedNext = renderedSeconds + nominalStep;
        double drift = expectedTargetSeconds - predictedNext;
        double deadband = DEADBAND_SECONDS + Math.min(0.03, smoothedJitterSeconds * 0.5);
        double rateMultiplier = 1.0;
        if (Math.abs(drift) > deadband) {
            double excess = drift > 0.0 ? drift - deadband : drift + deadband;
            double adjust = Math.max(-MAX_RATE_ADJUST, Math.min(MAX_RATE_ADJUST, excess * PROPORTIONAL_GAIN));
            rateMultiplier = 1.0 + adjust;
        }

        prevRenderedSeconds = renderedSeconds;
        double next = renderedSeconds + nominalStep * rateMultiplier;
        renderedSeconds = Math.max(renderedSeconds, Math.min(cap, next));
    }

    /**
     * Samples sub-tick interpolated time across {@code [prevRenderedSeconds, renderedSeconds]} for
     * C0-continuous high-FPS rendering between client ticks.
     */
    public double sampleSeconds(float partialTick) {
        if (!initialized) return 0.0;
        if (approaching || playbackRate <= 1.0e-4) return renderedSeconds;
        double alpha = Math.max(0.0, Math.min(1.0, partialTick));
        return prevRenderedSeconds + (renderedSeconds - prevRenderedSeconds) * alpha;
    }

    public void resetForBranch(double nextSceneLength, double startSeconds) {
        this.sceneLength = Math.max(0.0, nextSceneLength);
        double clamped = Math.max(0.0, Math.min(this.sceneLength, startSeconds));
        this.prevRenderedSeconds = clamped;
        this.renderedSeconds = clamped;
        this.expectedTargetSeconds = clamped;
        this.lastAuthoritativeSeconds = clamped;
        this.ticksSinceLastPacket = 0;
        this.receivedFrameThisTick = false;
        this.pendingInitialHold = holdInitialTick;
        this.initialized = true;
    }

    public int lastAcceptedSequence() { return lastAcceptedSequence; }
    public double playbackRate() { return playbackRate; }
    public double smoothedJitterSeconds() { return smoothedJitterSeconds; }

    public double prevRenderedSeconds() { return prevRenderedSeconds; }
    public double renderedSeconds() { return renderedSeconds; }
    public double targetSeconds() { return expectedTargetSeconds; }
    public double maxExtrapolationSeconds() { return maxExtrapolationSeconds; }
    public int ticksSinceLastPacket() { return ticksSinceLastPacket; }
    public boolean isStale(int timeoutTicks) { return initialized && ticksSinceLastPacket >= timeoutTicks; }
}
