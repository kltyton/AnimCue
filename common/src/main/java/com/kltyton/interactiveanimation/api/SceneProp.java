package com.kltyton.interactiveanimation.api;

import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Dynamic scene-owned virtual props (items or blocks) that attach to 6DoF sockets,
 * transfer smoothly between participants mid-scene, and optionally drop into the world on release.
 */
public final class SceneProp {
    private SceneProp() {}

    public enum OpType {
        SPAWN,
        TRANSFER,
        RELEASE
    }

    public record Spec(String id, ItemStack item, BlockState block, String attachRole, String attachSocket,
                       Vec3 localOffsetPx, Vec3 localRotationDeg, Vec3 scale) {
        public Spec {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Prop id must not be blank");
            if (attachRole == null || attachRole.isBlank()) throw new IllegalArgumentException("Prop attachRole must not be blank");
            attachSocket = attachSocket == null || attachSocket.isBlank() ? "right_hand" : attachSocket;
            localOffsetPx = localOffsetPx == null ? Vec3.ZERO : localOffsetPx;
            localRotationDeg = localRotationDeg == null ? Vec3.ZERO : localRotationDeg;
            scale = scale == null ? new Vec3(1.0, 1.0, 1.0) : scale;
        }

        public static Spec item(String id, ItemStack stack, String attachRole, String attachSocket) {
            return new Spec(id, Objects.requireNonNull(stack, "stack").copy(), null, attachRole, attachSocket,
                    Vec3.ZERO, Vec3.ZERO, new Vec3(1.0, 1.0, 1.0));
        }

        public static Spec block(String id, BlockState state, String attachRole, String attachSocket) {
            return new Spec(id, null, Objects.requireNonNull(state, "state"), attachRole, attachSocket,
                    Vec3.ZERO, Vec3.ZERO, new Vec3(1.0, 1.0, 1.0));
        }
    }

    public record Transfer(String propId, String targetRole, String targetSocket, double blendSeconds) {
        public Transfer {
            if (propId == null || propId.isBlank()) throw new IllegalArgumentException("propId must not be blank");
            if (targetRole == null || targetRole.isBlank()) throw new IllegalArgumentException("targetRole must not be blank");
            targetSocket = targetSocket == null || targetSocket.isBlank() ? "right_hand" : targetSocket;
            if (!Double.isFinite(blendSeconds) || blendSeconds < 0.0) {
                throw new IllegalArgumentException("Invalid blendSeconds");
            }
        }
    }
}
