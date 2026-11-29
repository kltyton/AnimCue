package com.kltyton.interactiveanimation.mixin.client;

import com.kltyton.interactiveanimation.client.compat.sbm.SbmPoseSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.github.mcmodderanchor.simplebedrockmodel.v1.client.bedrock.model.BedrockModel", remap = false)
abstract class SbmV1LegacyModelMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), require = 0)
    private void interactiveAnimation$enterSbmLegacy(CallbackInfo ci) {
        SbmPoseSession.enterV1Legacy(this);
    }

    @Inject(method = "renderToBuffer", at = @At("RETURN"), require = 0)
    private void interactiveAnimation$exitSbmLegacy(CallbackInfo ci) {
        SbmPoseSession.exit(this);
    }
}
