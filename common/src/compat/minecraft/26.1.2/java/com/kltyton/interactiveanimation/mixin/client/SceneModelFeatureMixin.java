package com.kltyton.interactiveanimation.mixin.client;

import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.render.ModelBones;
import com.kltyton.interactiveanimation.client.render.SceneRenderState;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelFeatureRenderer.class)
abstract class SceneModelFeatureMixin {
    @Unique private Runnable interactiveAnimation$restore;

    @Inject(method = "renderModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
    private void interactiveAnimation$applyPose(SubmitNodeStorage.ModelSubmit<?> submit, RenderType type, VertexConsumer buffer, OutlineBufferSource outlines, MultiBufferSource.BufferSource crumbling, CallbackInfo callback) {
        Model<?> model = submit.model();
        Object state = submit.state();
        if (state instanceof SceneRenderState scene) {
            var actor = scene.interactiveAnimation$actor();
            if (actor != null) {
                interactiveAnimation$restore = ModelBones.apply(actor, name -> ModelBones.find(model.root(), name));
            }
            int entityId = scene.interactiveAnimation$entityId();
            if (entityId >= 0 && BoneTransformCache.isSubscribed(entityId) && state instanceof EntityRenderState entityState) {
                float bodyYaw = actor != null ? (float) actor.pose().rotation().y : scene.interactiveAnimation$nativeYaw();
                ModelBones.captureSubscribedBones(entityId, new Vec3(entityState.x, entityState.y, entityState.z),
                        bodyYaw, scene.interactiveAnimation$entityScale(), name -> ModelBones.find(model.root(), name));
            }
        }
    }

    @Inject(method = "renderModel", at = @At("RETURN"))
    private void interactiveAnimation$restorePose(SubmitNodeStorage.ModelSubmit<?> submit, RenderType type, VertexConsumer buffer,
                                                  OutlineBufferSource outlines, MultiBufferSource.BufferSource crumbling, CallbackInfo callback) {
        if (interactiveAnimation$restore == null) return;
        interactiveAnimation$restore.run();
        interactiveAnimation$restore = null;
    }
}
