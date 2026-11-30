package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.asset.ScalarCurve;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.phys.Vec3;

/** Inverse Kinematics constraint declarations for hands, limbs, heads, spines, and multi-joint chains. */
public final class IkConstraint {
    private IkConstraint() {}

    public enum Type {
        /** Analytic two-bone IK (for explicit 2-segment chains or virtual bend-joint humanoid limbs). */
        TWO_BONE,
        /** Weighted look/aim IK distributed across one or more bones (e.g. torso + head). */
        AIM,
        /** Iterative FABRIK solver for 3+ bone chains (tails, necks, tentacles, robotic arms). */
        FABRIK;

        public static Type parse(String name) {
            if (name == null || name.isBlank()) return TWO_BONE;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Spec(String id, Type type, List<String> chain, List<Double> chainWeights,
                       String targetAnchor, Vec3 effectorOffset, Vec3 poleHint, ScalarCurve weight,
                       double maxReachRatio, double softZoneRatio,
                       double minAngleDeg, double maxAngleDeg,
                       double maxYawDeg, double maxPitchDeg, int maxIterations) {
        public Spec {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("IK constraint id must not be blank");
            Objects.requireNonNull(type, "type");
            chain = List.copyOf(Objects.requireNonNull(chain, "chain"));
            if (chain.isEmpty()) throw new IllegalArgumentException("IK chain must contain at least 1 bone");
            for (String bone : chain) {
                if (bone == null || bone.isBlank()) throw new IllegalArgumentException("IK chain contains blank bone");
            }
            chainWeights = chainWeights == null ? List.of() : List.copyOf(chainWeights);
            if (!chainWeights.isEmpty() && chainWeights.size() != chain.size()) {
                throw new IllegalArgumentException("IK chainWeights length must match chain length");
            }
            if (targetAnchor == null || targetAnchor.isBlank()) {
                throw new IllegalArgumentException("IK targetAnchor must not be blank");
            }
            effectorOffset = effectorOffset == null ? Vec3.ZERO : effectorOffset;
            poleHint = poleHint == null || poleHint.lengthSqr() < 1e-8 ? new Vec3(0.0, -0.35, -1.0) : poleHint.normalize();
            weight = weight == null ? ScalarCurve.ONE : weight;
            if (!Double.isFinite(maxReachRatio) || maxReachRatio <= 0.1 || maxReachRatio > 1.5) {
                throw new IllegalArgumentException("Invalid maxReachRatio");
            }
            if (!Double.isFinite(softZoneRatio) || softZoneRatio <= 0.5 || softZoneRatio > 1.0) {
                throw new IllegalArgumentException("Invalid softZoneRatio");
            }
            if (!Double.isFinite(minAngleDeg) || !Double.isFinite(maxAngleDeg) || maxAngleDeg < minAngleDeg) {
                throw new IllegalArgumentException("Invalid angle limits");
            }
            if (maxIterations < 1 || maxIterations > 32) {
                throw new IllegalArgumentException("Invalid maxIterations");
            }
        }

        public static Spec twoBone(String id, List<String> chain, String targetAnchor, Vec3 poleHint, ScalarCurve weight) {
            return new Spec(id, Type.TWO_BONE, chain, List.of(), targetAnchor, Vec3.ZERO, poleHint, weight,
                    0.998, 0.92, 0.0, 155.0, 180.0, 180.0, 1);
        }

        public static Spec aim(String id, List<String> chain, List<Double> chainWeights, String targetAnchor,
                               ScalarCurve weight, double maxYawDeg, double maxPitchDeg) {
            return new Spec(id, Type.AIM, chain, chainWeights, targetAnchor, Vec3.ZERO, new Vec3(0, 1, 0), weight,
                    0.998, 0.92, 0.0, 180.0, maxYawDeg, maxPitchDeg, 1);
        }

        public static Spec fabrik(String id, List<String> chain, String targetAnchor, Vec3 poleHint,
                                  ScalarCurve weight, int maxIterations) {
            return new Spec(id, Type.FABRIK, chain, List.of(), targetAnchor, Vec3.ZERO, poleHint, weight,
                    0.998, 0.95, 0.0, 165.0, 180.0, 180.0, maxIterations);
        }
    }
}
