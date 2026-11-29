package com.kltyton.interactiveanimation.client.render;

import com.kltyton.interactiveanimation.client.compat.playeranim.BendyLibPoseBridge;
import com.kltyton.interactiveanimation.client.compat.playeranim.LegacyPlayerCompat;
import com.kltyton.interactiveanimation.client.compat.playeranim.PalMoreLegacyBendsBridge;
import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

/** Complements 1.20.1 player models with AnimCue scale tracks and optional bendy-lib / PAL More Rotation bends. */
public final class LegacyPlayerBends {
    private LegacyPlayerBends() {}

    public static void apply(ClientActor actor, PlayerModel<?> player, boolean nativeLayer) {
        if (nativeLayer) {
            applyScales(actor, player);
            if (LegacyPlayerCompat.hasMoreRotation() && LegacyPlayerCompat.hasBendyLib()) {
                PalMoreLegacyBendsBridge.apply(actor, player);
            }
            return;
        }
        if (LegacyPlayerCompat.hasMoreRotation() && LegacyPlayerCompat.hasBendyLib()) {
            PalMoreLegacyBendsBridge.apply(actor, player);
        } else if (LegacyPlayerCompat.hasBendyLib()) {
            BendyLibPoseBridge.apply(actor, player);
        }
    }

    private static void applyScales(ClientActor actor, PlayerModel<?> player) {
        var bones = actor.bones();
        BoneTrack torso = bones.getOrDefault("torso", bones.get("body"));
        applyScalePair(actor, bones.get("head"), bones.get("hat"), player.head, player.hat);
        applyScalePair(actor, torso, bones.get("jacket"), player.body, player.jacket);
        applyScalePair(actor, bones.get("left_arm"), bones.get("left_sleeve"), player.leftArm, player.leftSleeve);
        applyScalePair(actor, bones.get("right_arm"), bones.get("right_sleeve"), player.rightArm, player.rightSleeve);
        applyScalePair(actor, bones.get("left_leg"), bones.get("left_pants"), player.leftLeg, player.leftPants);
        applyScalePair(actor, bones.get("right_leg"), bones.get("right_pants"), player.rightLeg, player.rightPants);
    }

    private static void applyScalePair(ClientActor actor, BoneTrack baseTrack, BoneTrack overlayTrack,
                                       ModelPart base, ModelPart overlay) {
        applyScalePart(actor, baseTrack, base);
        BoneTrack effectiveOverlay = overlayTrack != null && overlayTrack.hasScale() ? overlayTrack : baseTrack;
        applyScalePart(actor, effectiveOverlay, overlay);
    }

    private static void applyScalePart(ClientActor actor, BoneTrack track, ModelPart part) {
        if (track == null || !track.hasScale()) return;
        float sx = part.xScale, sy = part.yScale, sz = part.zScale;
        var scale = track.sample(actor.seconds()).scale();
        part.xScale *= (float) scale.x;
        part.yScale *= (float) scale.y;
        part.zScale *= (float) scale.z;
        LegacyActorRenderer.restoreAfterDraw(() -> {
            part.xScale = sx;
            part.yScale = sy;
            part.zScale = sz;
        });
    }
}
