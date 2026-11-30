package com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime;

import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.runtime.value.MutableObjectBinding;

public class MolangContext<T> {
    public T getEntity() { return null; }
    public void prepareEvaluation(float timeS) {}
    public MutableObjectBinding getVariableStorage() { return null; }
}
