package com.kltyton.interactiveanimation.scene.prop;

import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneSocket;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;

/**
 * Manages live virtual scene props (spawn, 6DoF socket attachment, smooth handoff transfer, and release).
 * Shared between server state tracking and client interpolated rendering.
 */
public final class ScenePropManager {
    public static final class ActiveProp {
        private final SceneProp.Spec initialSpec;
        private String attachRole;
        private String attachSocket;
        private SceneSocket.Transform transferFrom;
        private double transferStartSeconds;
        private double transferDurationSeconds;

        ActiveProp(SceneProp.Spec spec) {
            this.initialSpec = spec;
            this.attachRole = spec.attachRole();
            this.attachSocket = spec.attachSocket();
        }

        public String id() { return initialSpec.id(); }
        public SceneProp.Spec spec() { return initialSpec; }
        public String attachRole() { return attachRole; }
        public String attachSocket() { return attachSocket; }
        public boolean isTransferring(double seconds) {
            return transferFrom != null && transferDurationSeconds > 1e-5
                    && seconds < transferStartSeconds + transferDurationSeconds;
        }

        void beginTransfer(String nextRole, String nextSocket, SceneSocket.Transform fromSnapshot,
                           double nowSeconds, double blendSeconds) {
            this.attachRole = Objects.requireNonNull(nextRole, "nextRole");
            this.attachSocket = nextSocket == null || nextSocket.isBlank() ? "right_hand" : nextSocket;
            this.transferFrom = fromSnapshot;
            this.transferStartSeconds = nowSeconds;
            this.transferDurationSeconds = Math.max(0.0, blendSeconds);
        }

        public SceneSocket.Transform evaluateWorldTransform(double seconds,
                                                            BiFunction<String, String, SceneSocket.Transform> socketLookup) {
            SceneSocket.Transform target = socketLookup.apply(attachRole, attachSocket);
            if (target == null) return transferFrom;
            SceneSocket.Transform composed = target.composeLocal(
                    initialSpec.localOffsetPx().scale(1.0 / 16.0),
                    initialSpec.localRotationDeg());
            if (transferFrom != null && transferDurationSeconds > 1e-5) {
                double raw = (seconds - transferStartSeconds) / transferDurationSeconds;
                if (raw >= 1.0) {
                    transferFrom = null;
                    return composed;
                }
                double t = Math.max(0.0, raw);
                double eased = t * t * (3.0 - 2.0 * t);
                return transferFrom.lerp(composed, eased);
            }
            return composed;
        }
    }

    private final Map<String, ActiveProp> props = new LinkedHashMap<>();

    public ActiveProp spawn(SceneProp.Spec spec) {
        Objects.requireNonNull(spec, "spec");
        ActiveProp active = new ActiveProp(spec);
        props.put(spec.id(), active);
        return active;
    }

    public boolean transfer(SceneProp.Transfer transfer, double nowSeconds,
                            BiFunction<String, String, SceneSocket.Transform> socketLookup) {
        Objects.requireNonNull(transfer, "transfer");
        ActiveProp prop = props.get(transfer.propId());
        if (prop == null) return false;
        SceneSocket.Transform current = socketLookup == null ? null : prop.evaluateWorldTransform(nowSeconds, socketLookup);
        prop.beginTransfer(transfer.targetRole(), transfer.targetSocket(), current, nowSeconds, transfer.blendSeconds());
        return true;
    }

    public ActiveProp release(String propId) {
        if (propId == null) return null;
        return props.remove(propId);
    }

    public ActiveProp get(String propId) {
        return props.get(propId);
    }

    public Collection<ActiveProp> all() {
        return Collections.unmodifiableCollection(props.values());
    }

    public boolean isEmpty() {
        return props.isEmpty();
    }

    public void clear() {
        props.clear();
    }
}
