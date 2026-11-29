package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.playeranimationlibrarymorerotation.client.compat.PalMoreBendyCuboids;
import com.kltyton.playeranimationlibrarymorerotation.compat.PalMoreBendState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/** Applies 3-axis PAL More Rotation bends onto 1.20.1 bendy-lib PlayerModel parts and skin overlays. */
public final class PalMoreLegacyBendsBridge {
    private PalMoreLegacyBendsBridge() {}

    public static void apply(ClientActor actor, PlayerModel<?> player) {
        var bones = actor.bones();
        BoneTrack torso = bones.getOrDefault("torso", bones.get("body"));
        applyPair(actor, torso, bones.get("jacket"), player.body, player.jacket, Direction.DOWN);
        applyPair(actor, bones.get("left_arm"), bones.get("left_sleeve"), player.leftArm, player.leftSleeve, Direction.UP);
        applyPair(actor, bones.get("right_arm"), bones.get("right_sleeve"), player.rightArm, player.rightSleeve, Direction.UP);
        applyPair(actor, bones.get("left_leg"), bones.get("left_pants"), player.leftLeg, player.leftPants, Direction.UP);
        applyPair(actor, bones.get("right_leg"), bones.get("right_pants"), player.rightLeg, player.rightPants, Direction.UP);
    }

    private static void applyPair(ClientActor actor, BoneTrack baseTrack, BoneTrack overlayTrack,
                                  ModelPart base, ModelPart overlay, Direction direction) {
        applyPart(actor, baseTrack, base, direction);
        BoneTrack effectiveOverlay = overlayTrack != null && overlayTrack.hasBend() ? overlayTrack : baseTrack;
        applyPart(actor, effectiveOverlay, overlay, direction);
    }

    private static void applyPart(ClientActor actor, BoneTrack track, ModelPart part, Direction direction) {
        if (track == null || !track.hasBend()) return;
        BendyLibPoseBridge.ensureBendMutator(part, direction);
        var angle = track.bend().sample(actor.seconds()).scale(Math.PI / 180.0);
        PalMoreBendyCuboids.applyVectorBend(part, new PalMoreBendState(
                (float) angle.x, (float) angle.y, (float) angle.z,
                true, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, false
        ));
        LegacyActorRenderer.restoreAfterDraw(() -> PalMoreBendyCuboids.clearPartState(part));
    }
}
