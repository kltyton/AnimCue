package com.kltyton.interactiveanimation.client.anchor;

import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.client.socket.ClientSocketResolver;
import com.kltyton.interactiveanimation.scene.anchor.SemanticAnchorResolver;
import com.kltyton.interactiveanimation.scene.anchor.TargetAnchorRegistry;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Client-side Tier-1 (live bone) -> Tier-2 (semantic AABB) -> Tier-3 (explicit/provider) anchor resolver. */
public final class ClientAnchorResolver {
    private static final double PIXELS_PER_BLOCK = 16.0;

    private ClientAnchorResolver() {}

    public static TargetAnchor.Transform resolve(Entity target, Entity requester, TargetAnchor.Spec spec,
                                                 TargetAnchor.Provider customProvider, String requesterRole, double seconds) {
        return resolve(target, requester, spec, customProvider, requesterRole, seconds, Map.of());
    }

    public static TargetAnchor.Transform resolve(Entity target, Entity requester, TargetAnchor.Spec spec,
                                                 TargetAnchor.Provider customProvider, String requesterRole, double seconds,
                                                 Map<String, SceneSocket.Spec> sceneSockets) {
        if (customProvider != null) {
            TargetAnchor.Transform provided = customProvider.resolve(
                    new TargetAnchor.Context(spec != null ? spec.id() : "", requesterRole, requester, target, seconds));
            if (provided != null) return provided;
        }
        if (spec == null) return null;
        if (spec.explicitPosition() != null) {
            return SemanticAnchorResolver.resolve(target, requester, spec);
        }
        if (target != null && spec.socket() != null && !spec.socket().isBlank()) {
            SceneSocket.Transform sock = ClientSocketResolver.resolve(target, spec.socket(), sceneSockets, 1.0F);
            if (sock != null) {
                if (spec.boneOffset() != null && spec.boneOffset().lengthSqr() > 1e-10) {
                    sock = sock.composeLocal(spec.boneOffset().scale(1.0 / PIXELS_PER_BLOCK), Vec3.ZERO);
                }
                return sock.toAnchorTransform(SemanticAnchorResolver.metricsOf(target), TargetAnchor.ResolutionTier.LIVE_BONE);
            }
        }
        if (target != null && spec.bone() != null && !spec.bone().isBlank() && !spec.clearance()) {
            String resolvedBone = TargetAnchorRegistry.resolveBoneAlias(target.getType(), spec.bone());
            BoneTransformCache.LiveBone live = BoneTransformCache.query(target.getId(), resolvedBone);
            if (live == null && !resolvedBone.equals(spec.bone())) {
                live = BoneTransformCache.query(target.getId(), spec.bone());
            }
            if (live != null) {
                Quaternionf rot = live.worldRotation();
                Vec3 pos = live.worldPosition();
                if (spec.boneOffset() != null && spec.boneOffset().lengthSqr() > 1e-10) {
                    Vector3f offset = new Vector3f(
                            (float) (spec.boneOffset().x / PIXELS_PER_BLOCK * live.worldScale().x),
                            (float) (spec.boneOffset().y / PIXELS_PER_BLOCK * live.worldScale().y),
                            (float) (spec.boneOffset().z / PIXELS_PER_BLOCK * live.worldScale().z));
                    rot.transform(offset);
                    pos = pos.add(offset.x, offset.y, offset.z);
                }
                Vector3f forward = new Vector3f(0.0F, 0.0F, 1.0F);
                rot.transform(forward);
                Vec3 normal = new Vec3(forward.x, forward.y, forward.z);
                if (normal.lengthSqr() < 1e-8) normal = new Vec3(0.0, 0.0, 1.0);
                else normal = normal.normalize();
                float yaw = (float) Math.toDegrees(Math.atan2(-normal.x, normal.z));
                return new TargetAnchor.Transform(pos, rot, yaw, normal,
                        SemanticAnchorResolver.metricsOf(target), TargetAnchor.ResolutionTier.LIVE_BONE);
            }
        }
        return SemanticAnchorResolver.resolve(target, requester, spec);
    }
}
