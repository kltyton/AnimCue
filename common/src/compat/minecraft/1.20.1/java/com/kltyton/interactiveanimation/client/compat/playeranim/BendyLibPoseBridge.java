package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import io.github.kosmx.bendylib.ModelPartAccessor;
import io.github.kosmx.bendylib.MutableCuboid;
import io.github.kosmx.bendylib.impl.BendableCuboid;
import io.github.kosmx.bendylib.impl.ICuboid;
import java.util.Optional;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/** Applies single-axis bendy-lib vertex deformation (tracks + IK + blending) to 1.20.1 PlayerModel parts. */
public final class BendyLibPoseBridge {
    private BendyLibPoseBridge() {}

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

    public static void ensureBendMutator(ModelPart part, Direction direction) {
        int count = ModelPartAccessor.getCuboids(part).size();
        for (int index = 0; index < count; index++) {
            Optional<MutableCuboid> optional = ModelPartAccessor.optionalGetCuboid(part, index);
            if (optional.isEmpty()) continue;
            MutableCuboid mutable = optional.get();
            if (!mutable.hasMutator("bend")) {
                mutable.registerMutator("bend", data -> new BendableCuboid.Builder().setDirection(direction).build(data));
            }
        }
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
        float w = actor.boneBlendWeight();
        float bendX = hasTrackBend ? (float) Math.toRadians(actor.sampleBend(boneName, track).x) * w : 0.0F;
        if (hasIkBend) {
            bendX = BlendEvaluator.lerp(bendX, (float) Math.toRadians(ik.bendDeg().x), ik.weight() * w);
        }
        ensureBendMutator(part, direction);
        int count = ModelPartAccessor.getCuboids(part).size();
        boolean applied = false;
        for (int index = 0; index < count; index++) {
            Optional<MutableCuboid> optional = ModelPartAccessor.optionalGetCuboid(part, index);
            if (optional.isEmpty()) continue;
            MutableCuboid mutable = optional.get();
            ICuboid active = mutable.getAndActivateMutator("bend");
            if (active instanceof BendableCuboid cuboid) {
                cuboid.applyBend(0.0F, bendX);
                applied = true;
            }
        }
        if (applied) {
            LegacyActorRenderer.restoreAfterDraw(() -> clearPart(part));
        }
    }

    private static void clearPart(ModelPart part) {
        int count = ModelPartAccessor.getCuboids(part).size();
        for (int index = 0; index < count; index++) {
            Optional<MutableCuboid> optional = ModelPartAccessor.optionalGetCuboid(part, index);
            if (optional.isEmpty()) continue;
            MutableCuboid mutable = optional.get();
            ICuboid mutator = mutable.getMutator("bend");
            if (mutator instanceof BendableCuboid cuboid) {
                cuboid.applyBend(0.0F, 0.0F);
            }
            mutable.getAndActivateMutator(null);
        }
    }
}
