package com.kltyton.interactiveanimation.scene.layer;

import com.kltyton.interactiveanimation.api.BoneMask;
import com.kltyton.interactiveanimation.api.SceneLayer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-entity bone-level ownership arbiter (A15/A16).
 *
 * <p>Allows multiple scenes to run concurrently on the same entity when:</p>
 * <ul>
 *   <li>Their {@link BoneMask}s are disjoint (e.g., lower-body locomotion + upper-body emote), or</li>
 *   <li>The incoming layer is {@link SceneLayer.BlendMode#ADDITIVE}, or</li>
 *   <li>The incoming layer explicitly targets a higher {@code layerOrder} with {@link SceneLayer.BlendMode#MASKED_BLEND}.</li>
 * </ul>
 * <p>Only genuinely conflicting same-order {@code OVERRIDE} layers with overlapping masks are flagged
 * as conflicts for priority arbitration or preemption.</p>
 */
public final class BoneOwnershipArbiter {
    public record Claim(UUID sessionId, int priority, SceneLayer.Config layer) {}

    public record Evaluation(boolean compatible, List<Claim> conflictingClaims) {}

    private final Map<UUID, List<Claim>> entityClaims = new ConcurrentHashMap<>();

    /** Evaluates whether {@code incoming} can coexist on {@code entityUuid} without preempting existing claims. */
    public Evaluation evaluate(UUID entityUuid, Claim incoming) {
        if (entityUuid == null || incoming == null) return new Evaluation(true, List.of());
        List<Claim> current = entityClaims.get(entityUuid);
        if (current == null || current.isEmpty()) return new Evaluation(true, List.of());
        List<Claim> conflicts = new ArrayList<>();
        synchronized (current) {
            for (Claim existing : current) {
                if (existing.sessionId().equals(incoming.sessionId())) continue;
                if (conflicts(existing.layer(), incoming.layer())) {
                    conflicts.add(existing);
                }
            }
        }
        return new Evaluation(conflicts.isEmpty(), List.copyOf(conflicts));
    }

    /** Registers a bone ownership claim for {@code entityUuid}. */
    public void acquire(UUID entityUuid, Claim claim) {
        if (entityUuid == null || claim == null) return;
        List<Claim> list = entityClaims.computeIfAbsent(entityUuid, ignored -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(c -> c.sessionId().equals(claim.sessionId()));
            list.add(claim);
            list.sort(Comparator.comparingInt(c -> c.layer().layerOrder()));
        }
    }

    /** Releases all claims owned by {@code sessionId} across all entities. */
    public void releaseSession(UUID sessionId) {
        if (sessionId == null) return;
        entityClaims.forEach((entityId, list) -> {
            synchronized (list) {
                list.removeIf(c -> c.sessionId().equals(sessionId));
            }
        });
        entityClaims.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty();
            }
        });
    }

    /** Releases a single entity's claim for {@code sessionId}. */
    public void release(UUID entityUuid, UUID sessionId) {
        if (entityUuid == null || sessionId == null) return;
        List<Claim> list = entityClaims.get(entityUuid);
        if (list == null) return;
        synchronized (list) {
            list.removeIf(c -> c.sessionId().equals(sessionId));
            if (list.isEmpty()) entityClaims.remove(entityUuid, list);
        }
    }

    /** Returns the active ordered claims for {@code entityUuid} (lowest layerOrder first). */
    public List<Claim> claimsFor(UUID entityUuid) {
        if (entityUuid == null) return List.of();
        List<Claim> list = entityClaims.get(entityUuid);
        if (list == null) return List.of();
        synchronized (list) {
            return List.copyOf(list);
        }
    }

    /** Returns true if any active claim on {@code entityUuid} controls root motion. */
    public UUID rootMotionOwner(UUID entityUuid) {
        List<Claim> claims = claimsFor(entityUuid);
        for (int i = claims.size() - 1; i >= 0; i--) {
            Claim c = claims.get(i);
            if (!c.layer().isAdditive() && c.layer().mask().controlsRootMotion()) {
                return c.sessionId();
            }
        }
        return null;
    }

    /** Pure compatibility rule between two layer configs on the same entity. */
    public static boolean conflicts(SceneLayer.Config existing, SceneLayer.Config incoming) {
        if (existing == null || incoming == null) return true;
        // Additive overlays never conflict with underlying layers.
        if (incoming.mode() == SceneLayer.BlendMode.ADDITIVE || existing.mode() == SceneLayer.BlendMode.ADDITIVE) {
            return false;
        }
        // Disjoint bone masks (and disjoint root motion) never conflict.
        if (!existing.mask().overlaps(incoming.mask())) {
            return false;
        }
        // Masked blend on a distinct layerOrder can safely layer on top unless both fight over root motion.
        if (incoming.layerOrder() != existing.layerOrder()
                && (incoming.mode() == SceneLayer.BlendMode.MASKED_BLEND || existing.mode() == SceneLayer.BlendMode.MASKED_BLEND)
                && !(existing.mask().controlsRootMotion() && incoming.mask().controlsRootMotion())) {
            return false;
        }
        return true;
    }

    public void clear() {
        entityClaims.clear();
    }
}
