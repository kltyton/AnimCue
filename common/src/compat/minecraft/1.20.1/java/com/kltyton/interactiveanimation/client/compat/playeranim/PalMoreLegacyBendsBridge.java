package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.kltyton.playeranimationlibrarymorerotation.client.compat.PalMoreBendyCuboids;
import com.kltyton.playeranimationlibrarymorerotation.compat.PalMoreBendState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/** Applies 3-axis PAL More Rotation bends (tracks + IK + blending) onto 1.20.1 bendy-lib PlayerModel parts. */
public final class PalMoreLegacyBendsBridge {
    private PalMoreLegacyBendsBridge() {}

    public static void apply(ClientActor actor, PlayerModel<?> player) {
        if (!actor.hasActivePose()) return;
        var bones = actor.bones();
        BoneTrack torso = bones.getOrDefault("torso", bones.get("body"));
        applyPair(actor, "torso", torso, bones.get("jacket"), player.body, player.jacket, Direction.DOWN);
        applyPair(actor, "left_arm", bones.get("left_arm"), bones.get("left_sleeve"), player.leftArm, player.leftSleeve, Direction.UP);
        applyPair(actor, "right_arm", bones.get("right_arm"), bones.get("right_sleeve"), player.rightArm, player.rightSleeve, Direction.UP);
        applyPair(actor, "left_leg", bones.get("left_leg"), bones.get("left_pants"), player.leftLeg, player.leftPants, Direction.UP);
        applyPair(actor, "right_leg", bones.get("right_leg"), bones.get("right_pants"), player.rightLeg, player.rightPants, Direction.UP);
    }

    private static void applyPair(ClientActor actor, String boneName, BoneTrack baseTrack, BoneTrack overlayTrack,
                                  ModelPart base, ModelPart overlay, Direction direction) {
        applyPart(actor, boneName, baseTrack, base, direction);
        BoneTrack effectiveOverlay = overlayTrack != null && overlayTrack.hasBend() ? overlayTrack : baseTrack;
        applyPart(actor, boneName, effectiveOverlay, overlay, direction);
    }

    private static void applyPart(ClientActor actor, String boneName, BoneTrack track, ModelPart part, Direction direction) {
        SolvedBoneOverride ik = actor.ikOverride(boneName);
        boolean hasTrackBend = track != null && track.hasBend();
        boolean hasIkBend = ik != null && ik.hasBend() && ik.weight() > 1e-4F;
        if (!hasTrackBend && !hasIkBend) return;
        BendyLibPoseBridge.ensureBendMutator(part, direction);
        float w = actor.boneBlendWeight();
        float bx = 0.0F, by = 0.0F, bz = 0.0F;
        if (hasTrackBend) {
            var angle = actor.sampleBend(boneName, track).scale(Math.PI / 180.0);
            bx = (float) angle.x * w;
            by = (float) angle.y * w;
            bz = (float) angle.z * w;
        }
        if (hasIkBend) {
            float ikW = ik.weight() * w;
            bx = BlendEvaluator.lerp(bx, (float) Math.toRadians(ik.bendDeg().x), ikW);
            by = BlendEvaluator.lerp(by, (float) Math.toRadians(ik.bendDeg().y), ikW);
            bz = BlendEvaluator.lerp(bz, (float) Math.toRadians(ik.bendDeg().z), ikW);
        }
        PalMoreBendyCuboids.applyVectorBend(part, new PalMoreBendState(
                bx, by, bz, true, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, false
        ));
        LegacyActorRenderer.restoreAfterDraw(() -> PalMoreBendyCuboids.clearPartState(part));
    }
}
