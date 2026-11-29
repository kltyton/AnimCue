package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

/** Coordinates scale & bend dispatch cleanly while keeping optional dependencies isolated. */
public final class LegacyPlayerPoseApplier {
    private LegacyPlayerPoseApplier() {}

    public static void applyScales(ClientActor actor, PlayerModel<?> player) {
        var bones = actor.bones();
        applyScalePair(actor, bones.get("head"), bones.get("hat"), player.head, player.hat);
        applyScalePair(actor, bones.getOrDefault("torso", bones.get("body")), bones.get("jacket"), player.body, player.jacket);
        applyScalePair(actor, bones.get("left_arm"), bones.get("left_sleeve"), player.leftArm, player.leftSleeve);
        applyScalePair(actor, bones.get("right_arm"), bones.get("right_sleeve"), player.rightArm, player.rightSleeve);
        applyScalePair(actor, bones.get("left_leg"), bones.get("left_pants"), player.leftLeg, player.leftPants);
        applyScalePair(actor, bones.get("right_leg"), bones.get("right_pants"), player.rightLeg, player.rightPants);
    }

    public static void applyBends(ClientActor actor, PlayerModel<?> player, boolean moreRotation) {
        if (moreRotation) {
            PalMoreLegacyBendsBridge.apply(actor, player);
        } else {
            BendyLibPoseBridge.apply(actor, player);
        }
    }

    private static void applyScalePair(ClientActor actor, BoneTrack inherited, BoneTrack explicit,
                                       ModelPart base, ModelPart outer) {
        applyScalePart(actor, inherited, base);
        BoneTrack overlayTrack = explicit != null && explicit.hasScale() ? explicit : inherited;
        applyScalePart(actor, overlayTrack, outer);
    }

    private static void applyScalePart(ClientActor actor, BoneTrack track, ModelPart part) {
        if (track == null || !track.hasScale()) return;
        float sx = part.xScale, sy = part.yScale, sz = part.zScale;
        LegacyActorRenderer.restoreAfterDraw(() -> {
            part.xScale = sx;
            part.yScale = sy;
            part.zScale = sz;
        });
        var scale = track.sample(actor.seconds()).scale();
        part.xScale *= (float) scale.x;
        part.yScale *= (float) scale.y;
        part.zScale *= (float) scale.z;
    }
}
