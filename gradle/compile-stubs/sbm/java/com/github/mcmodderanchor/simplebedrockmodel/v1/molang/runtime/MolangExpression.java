package com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime;

public interface MolangExpression {
    double evaluate(MolangContext<?> context);
}
