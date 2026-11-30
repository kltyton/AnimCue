package com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value;

public class MutableObjectBinding implements ObjectValue {
    public MutableObjectBinding() {}
    @Override public ObjectProperty getProperty(String name) { return null; }
    @Override public boolean set(String name, Value value) { return false; }
}
