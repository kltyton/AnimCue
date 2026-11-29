package com.kltyton.interactiveanimation.mixin.client;

import com.kltyton.interactiveanimation.client.compat.sbm.SbmPoseSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance", remap = false)
abstract class SbmV2BakedModelMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), require = 0)
    private void interactiveAnimation$enterSbmBaked(CallbackInfo ci) {
        SbmPoseSession.enterV2(this);
    }

    @Inject(method = "renderToBuffer", at = @At("RETURN"), require = 0)
    private void interactiveAnimation$exitSbmBaked(CallbackInfo ci) {
        SbmPoseSession.exit(this);
    }
}
