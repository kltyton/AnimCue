package team.unnamed.mocha.runtime.value;

public interface ObjectValue extends Value {
    ObjectProperty getProperty(String name);
    default Value get(String name) { return Value.nil(); }
    default boolean set(String name, Value value) { return false; }
}
