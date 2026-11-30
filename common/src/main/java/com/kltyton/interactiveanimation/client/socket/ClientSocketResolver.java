package com.kltyton.interactiveanimation.client.socket;

import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Client-side 6DoF socket resolver that prioritizes live rendered model bones (Tier 1)
 * before falling back to {@link SocketRegistry} deterministic providers.
 */
public final class ClientSocketResolver {
    private static final double PIXELS_PER_BLOCK = 16.0;

    private ClientSocketResolver() {}

    public static SceneSocket.Transform resolve(Entity entity, String socketId,
                                                Map<String, SceneSocket.Spec> sceneSockets,
                                                float partialTick) {
        if (entity == null || socketId == null || socketId.isBlank()) return null;

        // 1. Check scene-authored socket definitions (bone + local offset + local rotation).
        if (sceneSockets != null) {
            SceneSocket.Spec spec = sceneSockets.get(socketId);
            if (spec != null) {
                SceneSocket.Transform base = resolveBoneOrEntityBase(entity, spec.bone(), partialTick);
                if (base != null) {
                    return base.composeLocal(spec.localOffsetPx().scale(1.0 / PIXELS_PER_BLOCK), spec.localRotationDeg());
                }
            }
        }

        // 2. Check live rendered bone matching socketId directly (e.g. GeckoLib/SBM locator/bone named "muzzle" or "door_handle_left").
        BoneTransformCache.LiveBone live = BoneTransformCache.query(entity.getId(), socketId);
        if (live != null) {
            return new SceneSocket.Transform(live.worldPosition(), live.worldRotation(), new Vec3(0, 0, 1));
        }

        // 3. Fallback to global SocketRegistry (entity / held item / vehicle providers).
        return SocketRegistry.resolveEntitySocket(entity, socketId, partialTick);
    }

    private static SceneSocket.Transform resolveBoneOrEntityBase(Entity entity, String boneName, float partialTick) {
        if (boneName != null && !boneName.isBlank()) {
            BoneTransformCache.LiveBone live = BoneTransformCache.query(entity.getId(), boneName);
            if (live != null) {
                return new SceneSocket.Transform(live.worldPosition(), live.worldRotation(), new Vec3(0, 0, 1));
            }
            SceneSocket.Transform semantic = SocketRegistry.builtinEntitySocket(entity, boneName.toLowerCase(java.util.Locale.ROOT));
            if (semantic != null) return semantic;
        }
        float yaw = entity.getYRot();
        return new SceneSocket.Transform(entity.position(),
                new Quaternionf().rotationY((float) Math.toRadians(-yaw)),
                new Vec3(-Math.sin(Math.toRadians(yaw)), 0.0, Math.cos(Math.toRadians(yaw))));
    }
}
