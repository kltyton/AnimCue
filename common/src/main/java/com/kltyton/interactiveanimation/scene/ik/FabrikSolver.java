package com.kltyton.interactiveanimation.scene.ik;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Iterative FABRIK (Forward And Backward Reaching Inverse Kinematics) solver for 3+ bone chains. */
public final class FabrikSolver {
    public record Result(List<Vec3> jointPositions, int iterationsUsed, double residualError, boolean converged) {}

    private static final double CONVERGENCE_EPS = 1e-4;

    private FabrikSolver() {}

    public static Result solve(List<Vec3> initialJoints, Vec3 targetPos, Vec3 poleHint,
                               int maxIterations, double softZoneRatio, double maxReachRatio) {
        if (initialJoints == null || initialJoints.size() < 2) {
            throw new IllegalArgumentException("FABRIK requires at least 2 joint positions");
        }
        int n = initialJoints.size();
        double[] lengths = new double[n - 1];
        double totalLength = 0.0;
        for (int i = 0; i < n - 1; i++) {
            lengths[i] = Math.max(IkMath.EPSILON, initialJoints.get(i + 1).distanceTo(initialJoints.get(i)));
            totalLength += lengths[i];
        }

        Vec3 root = initialJoints.get(0);
        Vec3 toTarget = targetPos.subtract(root);
        double rawDist = toTarget.length();
        Vec3 dirToTarget = IkMath.safeNormalize(toTarget, new Vec3(0.0, 0.0, 1.0));
        double effectiveDist = IkMath.softClampDistance(rawDist, totalLength, softZoneRatio, maxReachRatio);
        Vec3 effectiveTarget = root.add(dirToTarget.scale(effectiveDist));

        Vec3[] joints = initialJoints.toArray(new Vec3[0]);

        // Unreachable target: stretch smoothly along dirToTarget with subtle pole curvature if soft-clamped.
        if (rawDist >= totalLength * maxReachRatio) {
            joints[0] = root;
            for (int i = 0; i < n - 1; i++) {
                joints[i + 1] = joints[i].add(dirToTarget.scale(lengths[i]));
            }
            double err = joints[n - 1].distanceTo(targetPos);
            return new Result(List.of(joints), 1, err, err <= CONVERGENCE_EPS);
        }

        // Apply gentle initial pole bias to interior joints so straight collinear rest chains bend naturally.
        if (poleHint != null && poleHint.lengthSqr() > 1e-6) {
            Vec3 pole = IkMath.perpendicularUnit(poleHint, dirToTarget, new Vec3(0.0, 1.0, 0.0));
            for (int i = 1; i < n - 1; i++) {
                double frac = Math.sin(Math.PI * i / (n - 1));
                joints[i] = joints[i].add(pole.scale(0.05 * totalLength * frac));
            }
        }

        int iters = 0;
        int cap = Math.max(1, Math.min(32, maxIterations));
        double error = joints[n - 1].distanceTo(effectiveTarget);
        while (iters < cap && error > CONVERGENCE_EPS) {
            iters++;
            // Forward pass: pull end effector to effectiveTarget.
            joints[n - 1] = effectiveTarget;
            for (int i = n - 2; i >= 0; i--) {
                Vec3 dir = IkMath.safeNormalize(joints[i].subtract(joints[i + 1]), dirToTarget.scale(-1.0));
                joints[i] = joints[i + 1].add(dir.scale(lengths[i]));
            }
            // Backward pass: pin root and propagate forward.
            joints[0] = root;
            for (int i = 0; i < n - 1; i++) {
                Vec3 dir = IkMath.safeNormalize(joints[i + 1].subtract(joints[i]), dirToTarget);
                joints[i + 1] = joints[i].add(dir.scale(lengths[i]));
            }
            error = joints[n - 1].distanceTo(effectiveTarget);
        }

        var out = new ArrayList<Vec3>(n);
        for (Vec3 j : joints) out.add(j);
        return new Result(out, iters, joints[n - 1].distanceTo(targetPos), error <= CONVERGENCE_EPS);
    }
}
