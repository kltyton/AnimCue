package com.kltyton.interactiveanimation.client.compat.pal;

import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.world.phys.Vec3;

final class PalBoneTransforms {
    private PalBoneTransforms() {}

    static void reset(PlayerAnimBone bone) {
        bone.position.set(0, 0, 0);
        bone.rotation.set(0, 0, 0);
        bone.scale.set(1, 1, 1);
        bone.bend = 0;
    }

    static Vec3 getPosition(PlayerAnimBone bone) {
        return new Vec3(bone.position.x, bone.position.y, bone.position.z);
    }

    static Vec3 getRotationRad(PlayerAnimBone bone) {
        return new Vec3(bone.rotation.x, bone.rotation.y, bone.rotation.z);
    }

    static Vec3 getScale(PlayerAnimBone bone) {
        return new Vec3(bone.scale.x, bone.scale.y, bone.scale.z);
    }

    static void position(PlayerAnimBone bone, Vec3 value) {
        bone.position.set((float) value.x, (float) value.y, (float) value.z);
    }

    static void rotation(PlayerAnimBone bone, Vec3 value) {
        bone.rotation.set(radians(value.x), radians(value.y), radians(value.z));
    }

    static void rotationRad(PlayerAnimBone bone, Vec3 radians) {
        bone.rotation.set((float) radians.x, (float) radians.y, (float) radians.z);
    }

    static void scale(PlayerAnimBone bone, Vec3 value) {
        bone.scale.set((float) value.x, (float) value.y, (float) value.z);
    }

    private static float radians(double value) {
        return (float) Math.toRadians(value);
    }
}
