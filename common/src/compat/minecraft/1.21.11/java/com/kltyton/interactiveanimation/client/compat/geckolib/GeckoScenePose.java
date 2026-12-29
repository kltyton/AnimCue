package com.kltyton.interactiveanimation.client.compat.geckolib;

import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.render.SceneRenderState;
import com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.kltyton.interactiveanimation.scene.molang.compat.GeckoMolangBridge;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.phys.Vec3;

public final class GeckoScenePose {
    private static final String[] STANDARD_BONES = {"head", "body", "torso", "left_arm", "right_arm", "left_leg", "right_leg"};

    private GeckoScenePose() {}

    public static void apply(RenderPassInfo<?> pass, BoneSnapshots snapshots) {
        if (!(pass.renderState() instanceof SceneRenderState scene)) return;
        var actor = scene.interactiveAnimation$actor();
        if (actor != null && actor.hasActivePose()) {
            var prevRenderState = GeckoMolangBridge.enterRenderState(pass.renderState());
            try {
                applyActorPose(actor, snapshots);
            } finally {
                GeckoMolangBridge.exitRenderState(prevRenderState);
            }
        }
        int entityId = scene.interactiveAnimation$entityId();
        if (entityId >= 0 && BoneTransformCache.isSubscribed(entityId) && pass.renderState() instanceof EntityRenderState entityState) {
            float bodyYaw = actor != null ? (float) actor.pose().rotation().y : scene.interactiveAnimation$nativeYaw();
            captureSubscribedBones(entityId, new Vec3(entityState.x, entityState.y, entityState.z),
                    bodyYaw, scene.interactiveAnimation$entityScale(), snapshots);
        }
    }

    private static void applyActorPose(com.kltyton.interactiveanimation.client.playback.ClientActor actor, BoneSnapshots snapshots) {
        float w = actor.boneBlendWeight();
        Set<String> boneNames = new LinkedHashSet<>(actor.bones().keySet());
        boneNames.addAll(actor.ikOverrides().keySet());

        for (String name : boneNames) {
            var bone = snapshots.get(name).orElse(null);
            if (bone == null) {
                if (actor.bones().containsKey(name)) actor.missingBone(name);
                continue;
            }
            float outX = bone.getTranslateX(), outY = bone.getTranslateY(), outZ = bone.getTranslateZ();
            float outRx = bone.getRotX(), outRy = bone.getRotY(), outRz = bone.getRotZ();
            float outSx = bone.getScaleX(), outSy = bone.getScaleY(), outSz = bone.getScaleZ();
            boolean changedPos = false, changedRot = false, changedScale = false;

            BoneTrack track = actor.bones().get(name);
            if (track != null) {
                var pose = actor.sampleBone(name, track);
                if (track.hasPosition()) {
                    outX = BlendEvaluator.lerp(outX, (float) -pose.position().x, w);
                    outY = BlendEvaluator.lerp(outY, (float) pose.position().y, w);
                    outZ = BlendEvaluator.lerp(outZ, (float) pose.position().z, w);
                    changedPos = true;
                }
                if (track.hasRotation()) {
                    outRx = BlendEvaluator.lerpAngleRad(outRx, (float) -Math.toRadians(pose.rotation().x), w);
                    outRy = BlendEvaluator.lerpAngleRad(outRy, (float) -Math.toRadians(pose.rotation().y), w);
                    outRz = BlendEvaluator.lerpAngleRad(outRz, (float) Math.toRadians(pose.rotation().z), w);
                    changedRot = true;
                }
                if (track.hasScale()) {
                    outSx = BlendEvaluator.lerp(outSx, (float) pose.scale().x, w);
                    outSy = BlendEvaluator.lerp(outSy, (float) pose.scale().y, w);
                    outSz = BlendEvaluator.lerp(outSz, (float) pose.scale().z, w);
                    changedScale = true;
                }
            }

            SolvedBoneOverride ik = actor.ikOverride(name);
            if (ik != null && ik.weight() > 1e-4F) {
                float ikW = ik.weight() * w;
                if (ik.hasPosition()) {
                    outX -= (float) ik.positionDeltaPx().x * ikW;
                    outY += (float) ik.positionDeltaPx().y * ikW;
                    outZ += (float) ik.positionDeltaPx().z * ikW;
                    changedPos = true;
                }
                if (ik.hasRotation()) {
                    float ikRx = (float) -Math.toRadians(ik.rotationDeg().x);
                    float ikRy = (float) -Math.toRadians(ik.rotationDeg().y);
                    float ikRz = (float) Math.toRadians(ik.rotationDeg().z);
                    if (ik.additiveRotation()) {
                        outRx += ikRx * ikW;
                        outRy += ikRy * ikW;
                        outRz += ikRz * ikW;
                    } else {
                        outRx = BlendEvaluator.lerpAngleRad(outRx, ikRx, ikW);
                        outRy = BlendEvaluator.lerpAngleRad(outRy, ikRy, ikW);
                        outRz = BlendEvaluator.lerpAngleRad(outRz, ikRz, ikW);
                    }
                    changedRot = true;
                }
            }

            if (changedPos) bone.setTranslation(outX, outY, outZ);
            if (changedRot) bone.setRotation(outRx, outRy, outRz);
            if (changedScale) bone.setScale(outSx, outSy, outSz);
        }
    }

    private static void captureSubscribedBones(int entityId, Vec3 worldOrigin, float bodyYaw, float scale, BoneSnapshots snapshots) {
        Set<String> names = new LinkedHashSet<>();
        for (String std : STANDARD_BONES) names.add(std);
        names.addAll(BoneTransformCache.subscribedBones(entityId));
        for (String name : names) {
            var snap = snapshots.get(name).orElse(null);
            if (snap == null) continue;
            GeoBone target = snap.getBone();
            if (target == null) continue;

            // Walk full ancestor chain (root -> ... -> parent -> target) so child bones inherit parent transforms.
            var chain = new ArrayList<GeoBone>();
            for (GeoBone cursor = target; cursor != null; cursor = cursor.parent()) {
                chain.add(cursor);
            }
            Collections.reverse(chain);

            var nodes = new ArrayList<BoneHierarchyMath.BoneNode>(chain.size());
            for (GeoBone bone : chain) {
                var boneSnap = bone == target ? snap : snapshots.get(bone.name()).orElse(null);
                float tx = boneSnap != null && boneSnap.hasTranslation() ? boneSnap.getTranslateX() : 0.0F;
                float ty = boneSnap != null && boneSnap.hasTranslation() ? boneSnap.getTranslateY() : 0.0F;
                float tz = boneSnap != null && boneSnap.hasTranslation() ? boneSnap.getTranslateZ() : 0.0F;
                float rx = bone.baseRotX() + (boneSnap != null ? boneSnap.getRotX() : 0.0F);
                float ry = bone.baseRotY() + (boneSnap != null ? boneSnap.getRotY() : 0.0F);
                float rz = bone.baseRotZ() + (boneSnap != null ? boneSnap.getRotZ() : 0.0F);
                float sx = boneSnap != null && boneSnap.hasScale() ? boneSnap.getScaleX() : 1.0F;
                float sy = boneSnap != null && boneSnap.hasScale() ? boneSnap.getScaleY() : 1.0F;
                float sz = boneSnap != null && boneSnap.hasScale() ? boneSnap.getScaleZ() : 1.0F;
                nodes.add(new BoneHierarchyMath.BoneNode(
                        bone.pivotX(), bone.pivotY(), bone.pivotZ(),
                        tx, ty, tz, rx, ry, rz, sx, sy, sz));
            }
            var world = BoneHierarchyMath.evaluateBedrockChain(nodes, worldOrigin, bodyYaw, scale);
            BoneTransformCache.record(entityId, name, world.position(), world.rotation(), world.scale());
        }
    }
}
