package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonElement;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/** Numeric scalar timeline curve used for weights (e.g. IK constraint weights). */
public final class ScalarCurve {
    private record Frame(double before, double after, boolean spline) {}

    public static final ScalarCurve ZERO = constant(0.0);
    public static final ScalarCurve ONE = constant(1.0);

    private final double[] times;
    private final Frame[] frames;

    private ScalarCurve(TreeMap<Double, Frame> keys) {
        this.times = new double[keys.size()];
        this.frames = new Frame[keys.size()];
        int i = 0;
        for (Map.Entry<Double, Frame> entry : keys.entrySet()) {
            times[i] = entry.getKey();
            frames[i++] = entry.getValue();
        }
    }

    public static ScalarCurve constant(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Scalar curve value must be finite");
        var keys = new TreeMap<Double, Frame>();
        keys.put(0.0, new Frame(value, value, false));
        return new ScalarCurve(keys);
    }

    public static ScalarCurve linear(Map<Double, Double> points) {
        if (points == null || points.isEmpty()) return ONE;
        var keys = new TreeMap<Double, Frame>();
        for (var entry : points.entrySet()) {
            double t = entry.getKey();
            double v = entry.getValue();
            if (!Double.isFinite(t) || t < 0 || !Double.isFinite(v)) {
                throw new IllegalArgumentException("Invalid scalar keyframe at " + t);
            }
            keys.put(t == 0.0 ? 0.0 : t, new Frame(v, v, false));
        }
        return new ScalarCurve(keys);
    }

    public static ScalarCurve read(JsonElement json, double fallback) {
        TreeMap<Double, Frame> keys = new TreeMap<>();
        if (json == null || json.isJsonNull()) {
            keys.put(0.0, new Frame(fallback, fallback, false));
        } else if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            double v = finite(json);
            keys.put(0.0, new Frame(v, v, false));
        } else if (json.isJsonObject() && (json.getAsJsonObject().has("pre") || json.getAsJsonObject().has("post"))) {
            keys.put(0.0, frame(json));
        } else if (json.isJsonObject()) {
            for (var entry : json.getAsJsonObject().entrySet()) {
                double t = Double.parseDouble(entry.getKey());
                if (!Double.isFinite(t) || t < 0 || keys.putIfAbsent(t == 0.0 ? 0.0 : t, frame(entry.getValue())) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate scalar keyframe time " + entry.getKey());
                }
            }
            if (keys.isEmpty()) keys.put(0.0, new Frame(fallback, fallback, false));
        } else {
            throw new IllegalArgumentException("Expected numeric value or keyframe map for scalar curve");
        }
        return new ScalarCurve(keys);
    }

    private static Frame frame(JsonElement json) {
        if (!json.isJsonObject()) {
            double v = finite(json);
            return new Frame(v, v, false);
        }
        var obj = json.getAsJsonObject();
        JsonElement pre = obj.has("pre") ? obj.get("pre") : obj.get("post");
        JsonElement post = obj.has("post") ? obj.get("post") : pre;
        if (pre == null) throw new IllegalArgumentException("Scalar keyframe requires pre or post");
        String mode = obj.has("lerp_mode") ? obj.get("lerp_mode").getAsString() : "linear";
        if (!mode.equals("linear") && !mode.equals("catmullrom")) {
            throw new IllegalArgumentException("Unknown scalar interpolation " + mode);
        }
        return new Frame(finite(pre), finite(post), mode.equals("catmullrom"));
    }

    private static double finite(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected numeric scalar value");
        }
        double v = element.getAsDouble();
        if (!Double.isFinite(v)) throw new IllegalArgumentException("Scalar value must be finite");
        return v;
    }

    public double endTime() {
        return times[times.length - 1];
    }

    public double sample(double time) {
        int idx = Arrays.binarySearch(times, time);
        if (idx >= 0) return frames[idx].after;
        int next = -idx - 1;
        if (next == 0) return frames[0].before;
        if (next == times.length) return frames[next - 1].after;
        int prev = next - 1;
        Frame a = frames[prev];
        Frame b = frames[next];
        double f = (time - times[prev]) / (times[next] - times[prev]);
        if (!b.spline) return a.after + (b.before - a.after) * f;
        double p0 = prev > 0 ? frames[prev - 1].after : a.after;
        double p3 = next + 1 < frames.length ? frames[next + 1].before : b.before;
        double t2 = f * f;
        double t3 = t2 * f;
        return 0.5 * ((2.0 * a.after)
                + (-p0 + b.before) * f
                + (2.0 * p0 - 5.0 * a.after + 4.0 * b.before - p3) * t2
                + (-p0 + 3.0 * a.after - 3.0 * b.before + p3) * t3);
    }

    public double sampleClamped01(double time) {
        return Math.max(0.0, Math.min(1.0, sample(time)));
    }
}
