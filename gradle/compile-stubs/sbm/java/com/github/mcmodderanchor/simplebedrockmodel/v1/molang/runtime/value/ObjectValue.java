package com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value;

public interface ObjectValue extends Value {
    ObjectProperty getProperty(String name);
    default boolean set(String name, Value value) { return false; }
}
