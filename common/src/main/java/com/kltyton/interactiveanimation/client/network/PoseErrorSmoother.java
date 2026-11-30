package com.kltyton.interactiveanimation.client.network;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** Exponentially decays visual residual error after sudden network lag snaps or branch reconciliation. */
public final class PoseErrorSmoother {
    private static final double DEFAULT_TAU_SECONDS = 0.085;
    private static final double CLEAR_THRESHOLD_SQ = 1e-7;

    private record Residual(Vec3 posOffset, Vec3 rotOffset) {}

    private final Map<Integer, Residual> residuals = new HashMap<>();
    private final double tauSeconds;

    public PoseErrorSmoother() {
        this(DEFAULT_TAU_SECONDS);
    }

    public PoseErrorSmoother(double tauSeconds) {
        this.tauSeconds = Math.max(0.01, tauSeconds);
    }

    public void recordDiscontinuity(int roleIndex, BoneTrack.Pose previousVisual, BoneTrack.Pose newAuthoritative) {
        if (previousVisual == null || newAuthoritative == null) return;
        Vec3 posErr = previousVisual.position().subtract(newAuthoritative.position());
        Vec3 rotErr = previousVisual.rotation().subtract(newAuthoritative.rotation());
        if (posErr.lengthSqr() < CLEAR_THRESHOLD_SQ && rotErr.lengthSqr() < CLEAR_THRESHOLD_SQ) return;
        residuals.put(roleIndex, new Residual(posErr, rotErr));
    }

    public void decay(double deltaSeconds) {
        if (residuals.isEmpty() || deltaSeconds <= 0.0) return;
        double factor = Math.exp(-deltaSeconds / tauSeconds);
        var it = residuals.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Residual r = entry.getValue();
            Vec3 nextPos = r.posOffset().scale(factor);
            Vec3 nextRot = r.rotOffset().scale(factor);
            if (nextPos.lengthSqr() < CLEAR_THRESHOLD_SQ && nextRot.lengthSqr() < CLEAR_THRESHOLD_SQ) {
                it.remove();
            } else {
                entry.setValue(new Residual(nextPos, nextRot));
            }
        }
    }

    public BoneTrack.Pose apply(int roleIndex, BoneTrack.Pose base) {
        Residual r = residuals.get(roleIndex);
        if (r == null) return base;
        return new BoneTrack.Pose(base.position().add(r.posOffset()),
                base.rotation().add(r.rotOffset()), base.scale());
    }

    public boolean hasResiduals() {
        return !residuals.isEmpty();
    }

    public void clear() {
        residuals.clear();
    }
}
