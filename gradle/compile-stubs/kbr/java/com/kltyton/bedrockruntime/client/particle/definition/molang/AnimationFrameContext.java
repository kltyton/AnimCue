package com.kltyton.bedrockruntime.client.particle.definition.molang;

/** Compile-time signature only. Never included in AnimCue artifacts. */
public final class AnimationFrameContext implements AutoCloseable {
    public static native AnimationFrameContext enter(double seconds);
    public native void close();
}
