package com.kltyton.interactiveanimation.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;

/** Client-only PoseStack rotation adapter for MC 1.20.1–26.2. */
final class PoseStackCompat {
    private PoseStackCompat() {}

    static void rotate(PoseStack poses, Quaternionf rotation) {
        poses.mulPose(rotation);
    }
}
