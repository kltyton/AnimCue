package com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime;

import org.joml.Quaternionf;
import org.joml.Vector3f;

public class BoneState {
    public float x;
    public float y;
    public float z;
    public final Quaternionf rotation = new Quaternionf();
    public final Vector3f rotationInEuler = new Vector3f();
    public float xScale;
    public float yScale;
    public float zScale;
}
