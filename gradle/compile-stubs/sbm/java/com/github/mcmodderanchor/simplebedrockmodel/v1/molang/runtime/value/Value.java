package com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value;

public interface Value {
    static Value of(double value) { throw new UnsupportedOperationException(); }
    static Value of(boolean value) { throw new UnsupportedOperationException(); }
    static Value nil() { throw new UnsupportedOperationException(); }
    default double getAsNumber() { return 0.0; }
    default boolean getAsBoolean() { return false; }
}
