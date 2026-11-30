package com.kltyton.interactiveanimation.scene.anchor;

import com.kltyton.interactiveanimation.api.SceneSubject;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure hierarchical bone-chain forward kinematics matching GeckoLib 5 / Bedrock PoseStack order:
 * for each bone from root down to target:
 * {@code translate(-tx/16, ty/16, tz/16) -> translate(+pivot/16) -> rotateZYX(rz, ry, rx) -> scale(s)}
 * and for every ancestor (not the target itself): {@code translate(-pivot/16)} before descending.
 */
public final class BoneHierarchyMath {
    private static final float PIXELS_PER_BLOCK = 16.0F;

    public record BoneNode(float pivotX, float pivotY, float pivotZ,
                           float translateX, float translateY, float translateZ,
                           float rotX, float rotY, float rotZ,
                           float scaleX, float scaleY, float scaleZ) {}

    public record WorldTransform(Vec3 position, Quaternionf rotation, Vec3 scale) {}

    private BoneHierarchyMath() {}

    /**
     * Evaluates the world-space transform of the final bone in {@code rootToTarget}
     * (ordered from outermost ancestor at index 0 to target bone at {@code size - 1}).
     */
    public static WorldTransform evaluateBedrockChain(List<BoneNode> rootToTarget,
                                                      Vec3 entityWorldOrigin,
                                                      float bodyYawDeg,
                                                      float entityScale) {
        Matrix4f model = new Matrix4f();
        int count = rootToTarget.size();
        for (int i = 0; i < count; i++) {
            BoneNode node = rootToTarget.get(i);
            if (node.translateX() != 0.0F || node.translateY() != 0.0F || node.translateZ() != 0.0F) {
                model.translate(-node.translateX() / PIXELS_PER_BLOCK,
                        node.translateY() / PIXELS_PER_BLOCK,
                        node.translateZ() / PIXELS_PER_BLOCK);
            }
            model.translate(node.pivotX() / PIXELS_PER_BLOCK,
                    node.pivotY() / PIXELS_PER_BLOCK,
                    node.pivotZ() / PIXELS_PER_BLOCK);
            if (node.rotZ() != 0.0F) model.rotateZ(node.rotZ());
            if (node.rotY() != 0.0F) model.rotateY(node.rotY());
            if (node.rotX() != 0.0F) model.rotateX(node.rotX());
            if (node.scaleX() != 1.0F || node.scaleY() != 1.0F || node.scaleZ() != 1.0F) {
                model.scale(node.scaleX(), node.scaleY(), node.scaleZ());
            }
            if (i < count - 1) {
                model.translate(-node.pivotX() / PIXELS_PER_BLOCK,
                        -node.pivotY() / PIXELS_PER_BLOCK,
                        -node.pivotZ() / PIXELS_PER_BLOCK);
            }
        }

        float s = entityScale > 0.0F ? entityScale : 1.0F;
        Vector3f modelPos = model.getTranslation(new Vector3f());
        Vector3f modelScale = model.getScale(new Vector3f());
        Quaternionf modelRot = model.getUnnormalizedRotation(new Quaternionf()).normalize();

        // Bedrock model space (-Z forward, -X left) -> entity-local space (+Z forward, +X left) via rotY(180):
        // (-mx, +my, -mz), then rotated to world space by SceneSubject.Frame(origin, bodyYaw).
        var frame = new SceneSubject.Frame(entityWorldOrigin, bodyYawDeg);
        Vec3 entityLocal = new Vec3(-modelPos.x * s, modelPos.y * s, -modelPos.z * s);
        Vec3 worldPos = frame.position().add(frame.offset(entityLocal));

        Quaternionf basisFlip = new Quaternionf().rotationY((float) Math.PI);
        Quaternionf entityLocalRot = new Quaternionf(basisFlip).mul(modelRot).mul(basisFlip);
        Quaternionf worldRot = new Quaternionf()
                .rotationY((float) Math.toRadians(-bodyYawDeg))
                .mul(entityLocalRot)
                .normalize();
        Vec3 worldScale = new Vec3(modelScale.x * s, modelScale.y * s, modelScale.z * s);
        return new WorldTransform(worldPos, worldRot, worldScale);
    }
}
