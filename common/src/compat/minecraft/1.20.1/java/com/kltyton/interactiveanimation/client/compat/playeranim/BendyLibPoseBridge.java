package com.kltyton.interactiveanimation.client.compat.playeranim;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import com.kltyton.interactiveanimation.client.render.LegacyActorRenderer;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import io.github.kosmx.bendylib.ModelPartAccessor;
import io.github.kosmx.bendylib.MutableCuboid;
import io.github.kosmx.bendylib.impl.BendableCuboid;
import io.github.kosmx.bendylib.impl.ICuboid;
import java.util.Optional;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/** Applies single-axis bendy-lib vertex deformation directly to 1.20.1 PlayerModel parts and skin overlays. */
public final class BendyLibPoseBridge {
    private BendyLibPoseBridge() {}

    public static void apply(ClientActor actor, PlayerModel<?> player) {
        var bones = actor.bones();
        BoneTrack torso = bones.getOrDefault("torso", bones.get("body"));
        applyPair(actor, torso, bones.get("jacket"), player.body, player.jacket, Direction.DOWN);
        applyPair(actor, bones.get("left_arm"), bones.get("left_sleeve"), player.leftArm, player.leftSleeve, Direction.UP);
        applyPair(actor, bones.get("right_arm"), bones.get("right_sleeve"), player.rightArm, player.rightSleeve, Direction.UP);
        applyPair(actor, bones.get("left_leg"), bones.get("left_pants"), player.leftLeg, player.leftPants, Direction.UP);
        applyPair(actor, bones.get("right_leg"), bones.get("right_pants"), player.rightLeg, player.rightPants, Direction.UP);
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

    private static void applyPair(ClientActor actor, BoneTrack baseTrack, BoneTrack overlayTrack,
                                  ModelPart base, ModelPart overlay, Direction direction) {
        applyPart(actor, baseTrack, base, direction);
        BoneTrack effectiveOverlay = overlayTrack != null && overlayTrack.hasBend() ? overlayTrack : baseTrack;
        applyPart(actor, effectiveOverlay, overlay, direction);
    }

    private static void applyPart(ClientActor actor, BoneTrack track, ModelPart part, Direction direction) {
        if (track == null || !track.hasBend()) return;
        float bendX = (float) Math.toRadians(track.bend().sample(actor.seconds()).x);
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
