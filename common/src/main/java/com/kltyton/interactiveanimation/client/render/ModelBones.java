package com.kltyton.interactiveanimation.client.render;

import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.compat.ExternalPoseBridgeRegistry;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.compat.ExternalPoseCollaborator;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.entity.VanillaEntityRigAdapter;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class ModelBones {
    private static final String[] STANDARD_CAPTURE_BONES = {
            "head", "body", "left_arm", "right_arm", "left_leg", "right_leg"
    };

    private ModelBones() {}

    public static Runnable apply(ClientActor actor, Function<String, ModelPart> lookup) {
        if (actor == null || !actor.hasActivePose()) return () -> {};
        if (actor.visual() instanceof Entity entity && PlayerPoseOwnership.nativeLayer(entity)) return () -> {};

        float boneWeight = actor.boneBlendWeight();
        ExternalPoseBridgeRegistry.ExternalPose externalPose = (boneWeight < 0.9999F && actor.bound() != null)
                ? ExternalPoseCollaborator.sample(actor.bound(), 0.0F) : null;
        Set<String> boneNames = new LinkedHashSet<>(actor.bones().keySet());
        boneNames.addAll(actor.ikOverrides().keySet());

        List<Runnable> restore = new ArrayList<>(boneNames.size());
        for (String name : boneNames) {
            var part = VanillaEntityRigAdapter.resolveBone(name, lookup);
            if (part == null) {
                if (actor.bones().containsKey(name)) actor.missingBone(name);
                continue;
            }
            PartPose initial = part.storePose();
            float initX = part.x, initY = part.y, initZ = part.z;
            float initRx = part.xRot, initRy = part.yRot, initRz = part.zRot;
            float sx = part.xScale, sy = part.yScale, sz = part.zScale;
            restore.add(() -> {
                part.loadPose(initial);
                part.xScale = sx;
                part.yScale = sy;
                part.zScale = sz;
            });

            BoneTrack track = actor.bones().get(name);
            float targetX = initX;
            float targetY = initY;
            float targetZ = initZ;
            float targetRx = initRx;
            float targetRy = initRy;
            float targetRz = initRz;
            float targetSx = sx;
            float targetSy = sy;
            float targetSz = sz;

            if (track != null) {
                var pose = actor.sampleBone(name, track);
                if (externalPose != null) {
                    BoneTrack.Pose extBone = externalPose.bones().get(name);
                    if (extBone != null) {
                        pose = ExternalPoseCollaborator.blendWithExternal(extBone, pose, boneWeight);
                    }
                }
                part.resetPose();
                targetX = part.x + (float) pose.position().x;
                targetY = part.y - (float) pose.position().y;
                targetZ = part.z + (float) pose.position().z;
                targetRx = part.xRot + (float) Math.toRadians(pose.rotation().x);
                targetRy = part.yRot + (float) Math.toRadians(pose.rotation().y);
                targetRz = part.zRot + (float) Math.toRadians(pose.rotation().z);
                targetSx = sx * (float) pose.scale().x;
                targetSy = sy * (float) pose.scale().y;
                targetSz = sz * (float) pose.scale().z;
                part.loadPose(initial);
            }

            // Blend native pose -> AnimCue keyframe pose by boneWeight.
            float blendedX = BlendEvaluator.lerp(initX, targetX, boneWeight);
            float blendedY = BlendEvaluator.lerp(initY, targetY, boneWeight);
            float blendedZ = BlendEvaluator.lerp(initZ, targetZ, boneWeight);
            float blendedRx = BlendEvaluator.lerpAngleRad(initRx, targetRx, boneWeight);
            float blendedRy = BlendEvaluator.lerpAngleRad(initRy, targetRy, boneWeight);
            float blendedRz = BlendEvaluator.lerpAngleRad(initRz, targetRz, boneWeight);
            float blendedSx = BlendEvaluator.lerp(sx, targetSx, boneWeight);
            float blendedSy = BlendEvaluator.lerp(sy, targetSy, boneWeight);
            float blendedSz = BlendEvaluator.lerp(sz, targetSz, boneWeight);

            // Overlay solved IK constraint if present for this bone.
            SolvedBoneOverride ik = actor.ikOverride(name);
            if (ik != null && ik.weight() > 1e-4F) {
                float ikW = ik.weight() * boneWeight;
                if (ik.hasPosition()) {
                    blendedX += (float) ik.positionDeltaPx().x * ikW;
                    blendedY -= (float) ik.positionDeltaPx().y * ikW;
                    blendedZ += (float) ik.positionDeltaPx().z * ikW;
                }
                if (ik.hasRotation()) {
                    float ikRx = (float) Math.toRadians(ik.rotationDeg().x);
                    float ikRy = (float) Math.toRadians(ik.rotationDeg().y);
                    float ikRz = (float) Math.toRadians(ik.rotationDeg().z);
                    if (ik.additiveRotation()) {
                        blendedRx += ikRx * ikW;
                        blendedRy += ikRy * ikW;
                        blendedRz += ikRz * ikW;
                    } else {
                        blendedRx = BlendEvaluator.lerpAngleRad(blendedRx, ikRx, ikW);
                        blendedRy = BlendEvaluator.lerpAngleRad(blendedRy, ikRy, ikW);
                        blendedRz = BlendEvaluator.lerpAngleRad(blendedRz, ikRz, ikW);
                    }
                }
            }

            part.x = blendedX;
            part.y = blendedY;
            part.z = blendedZ;
            part.xRot = blendedRx;
            part.yRot = blendedRy;
            part.zRot = blendedRz;
            part.xScale = blendedSx;
            part.yScale = blendedSy;
            part.zScale = blendedSz;
        }
        return () -> restore.forEach(Runnable::run);
    }

    /** Captures live world-space positions of vanilla ModelParts for subscribed anchor targets. */
    public static void captureSubscribedBones(Entity entity, float bodyYaw, Function<String, ModelPart> lookup) {
        if (entity == null || !BoneTransformCache.isSubscribed(entity.getId())) return;
        float scale = com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat.entityScale(entity);
        captureSubscribedBones(entity.getId(), entity.position(), bodyYaw, scale, lookup);
    }

    /** Version-independent live ModelPart world-space capture usable by both legacy and modern 26.x renderers. */
    public static void captureSubscribedBones(int entityId, Vec3 worldOrigin, float bodyYaw, float scale,
                                              Function<String, ModelPart> lookup) {
        if (entityId < 0 || worldOrigin == null || lookup == null || !BoneTransformCache.isSubscribed(entityId)) return;
        float effectiveScale = scale > 0.0F ? scale : 1.0F;
        var frame = new SceneSubject.Frame(worldOrigin, bodyYaw);
        Quaternionf baseRot = new Quaternionf().rotationY((float) Math.toRadians(-bodyYaw));
        Set<String> names = new LinkedHashSet<>();
        for (String std : STANDARD_CAPTURE_BONES) names.add(std);
        names.addAll(BoneTransformCache.subscribedBones(entityId));
        for (String name : names) {
            ModelPart part = lookup.apply(name);
            if (part == null) continue;
            // Vanilla ModelPart origin is at y = 24px above feet, +Y downward, +Z backward, +X left.
            Vec3 local = new Vec3(
                    (part.x / 16.0) * effectiveScale,
                    ((24.0 - part.y) / 16.0) * effectiveScale,
                    (-part.z / 16.0) * effectiveScale);
            Vec3 worldPos = frame.position().add(frame.offset(local));
            Quaternionf worldRot = new Quaternionf(baseRot).rotateZYX(part.zRot, part.yRot, part.xRot);
            Vec3 worldScale = new Vec3(part.xScale * effectiveScale, part.yScale * effectiveScale, part.zScale * effectiveScale);
            BoneTransformCache.record(entityId, name, worldPos, worldRot, worldScale);
        }
    }

    public static ModelPart find(ModelPart root, String name) {
        if (name.equals("root")) return root;
        return ModelPartTraversal.parts(root).filter(part -> part.hasChild(name)).findFirst().map(part -> part.getChild(name)).orElse(null);
    }
}
