package team.unnamed.mocha.runtime;

import team.unnamed.mocha.parser.ast.Expression;
import team.unnamed.mocha.runtime.value.Value;

public interface ExecutionContext<T> {
    T entity();
    Value eval(Expression expression);
    Object flag();
    void flag(Object flag);
}
