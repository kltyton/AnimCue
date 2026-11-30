package org.redlance.mocha.runtime.value;

import org.redlance.mocha.runtime.ExecutionContext;

public interface Function<T> extends Value {
    interface Arguments {}
    Value evaluate(ExecutionContext<T> context, Arguments args);
    default Value evaluate(ExecutionContext<T> context) { return Value.nil(); }
}
