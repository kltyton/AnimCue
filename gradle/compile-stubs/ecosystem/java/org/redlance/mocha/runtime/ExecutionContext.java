package org.redlance.mocha.runtime;

import org.redlance.mocha.parser.ast.Expression;
import org.redlance.mocha.runtime.value.Value;

public interface ExecutionContext<T> {
    T entity();
    Value eval(Expression expression);
    Object flag();
    void flag(Object flag);
}
