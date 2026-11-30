package team.unnamed.mocha.runtime.value;

public interface Value {
    static Value of(double value) { throw new UnsupportedOperationException(); }
    static Value of(float value) { throw new UnsupportedOperationException(); }
    static Value of(boolean value) { throw new UnsupportedOperationException(); }
    static Value nil() { throw new UnsupportedOperationException(); }
    default float getAsNumber() { return 0.0F; }
    default boolean getAsBoolean() { return false; }
}
