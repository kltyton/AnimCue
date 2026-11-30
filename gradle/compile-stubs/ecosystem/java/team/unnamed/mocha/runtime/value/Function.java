package team.unnamed.mocha.runtime.value;

import team.unnamed.mocha.runtime.ExecutionContext;

public interface Function<T> extends Value {
    interface Arguments {}
    Value evaluate(ExecutionContext<T> context, Arguments args);
    default Value evaluate(ExecutionContext<T> context) { return Value.nil(); }
}
