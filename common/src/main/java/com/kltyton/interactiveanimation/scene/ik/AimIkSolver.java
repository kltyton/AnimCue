package com.kltyton.interactiveanimation.scene.ik;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Weighted LookAt / Aim IK solver distributed across one or more bones (e.g. torso + head).
 * Automatically leans torso and pitches head downward for short targets (baby zombie)
 * or upward for tall targets (iron golem / enderman) within safe anatomical angular limits.
 */
public final class AimIkSolver {
    public record BoneAim(String bone, Vec3 rotationDeltaDeg) {}

    private AimIkSolver() {}

    /**
     * Computes clamped pitch (X) and yaw (Y) rotation deltas in degrees for a chain aiming from {@code originLocal}
     * toward {@code targetLocal} in entity-local Y-up space (+Z forward, +X left, +Y up).
     */
    public static List<BoneAim> solve(List<String> chain, List<Double> rawWeights,
                                      Vec3 originLocal, Vec3 targetLocal,
                                      double maxYawDeg, double maxPitchDeg) {
        if (chain == null || chain.isEmpty()) return List.of();
        Vec3 delta = targetLocal.subtract(originLocal);
        double horiz = Math.hypot(delta.x, delta.z);
        if (horiz < IkMath.EPSILON && Math.abs(delta.y) < IkMath.EPSILON) {
            return List.of();
        }
        // In entity-local space (+Z forward, +X left, +Y up):
        //   Looking UP (+Y) -> negative ModelPart xRot (pitch < 0).
        //   Looking DOWN (-Y) -> positive ModelPart xRot (pitch > 0).
        //   Looking LEFT (+X) -> negative ModelPart yRot (yaw < 0) when entity faces +Z.
        //   Let's verify ModelPart head yRot in MC: yRot = -headYawRad (positive headYaw looks right, negative looks left);
        //   wait: in MC LivingEntityRenderer, scale(-1,-1,1) + rotY(180):
        //   A positive ModelPart yRot rotates local (0, 0, -1) [forward] toward (-sin(y), 0, -cos(y)) [RIGHT in entity space!].
        //   So looking LEFT (+X) requires negative yRot, looking RIGHT (-X) requires positive yRot!
        double pitchDeg = Math.toDegrees(Math.atan2(-delta.y, Math.max(IkMath.EPSILON, horiz)));
        double yawDeg = Math.toDegrees(Math.atan2(-delta.x, delta.z));

        double clampedPitch = IkMath.clamp(pitchDeg, -Math.abs(maxPitchDeg), Math.abs(maxPitchDeg));
        double clampedYaw = IkMath.clamp(yawDeg, -Math.abs(maxYawDeg), Math.abs(maxYawDeg));

        double[] weights = normalizeWeights(chain.size(), rawWeights);
        var result = new ArrayList<BoneAim>(chain.size());
        for (int i = 0; i < chain.size(); i++) {
            double w = weights[i];
            result.add(new BoneAim(chain.get(i), new Vec3(clampedPitch * w, clampedYaw * w, 0.0)));
        }
        return result;
    }

    private static double[] normalizeWeights(int count, List<Double> raw) {
        double[] out = new double[count];
        double sum = 0.0;
        if (raw != null && raw.size() == count) {
            for (int i = 0; i < count; i++) {
                double v = Math.max(0.0, raw.get(i));
                out[i] = v;
                sum += v;
            }
        }
        if (sum <= IkMath.EPSILON) {
            double equal = 1.0 / count;
            for (int i = 0; i < count; i++) out[i] = equal;
        } else if (sum > 1.0) {
            for (int i = 0; i < count; i++) out[i] /= sum;
        }
        return out;
    }
}
