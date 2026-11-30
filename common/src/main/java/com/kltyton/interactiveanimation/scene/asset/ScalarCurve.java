package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonElement;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * Scalar timeline curve used for IK weights and dynamic effect parameters,
 * supporting both static numbers (fast path) and live MoLang expressions.
 */
public final class ScalarCurve {
    private record Frame(MolangExpression before, MolangExpression after, boolean spline) {
        boolean isConstant() {
            return before.isConstant() && after.isConstant();
        }
    }

    public static final ScalarCurve ZERO = constant(0.0);
    public static final ScalarCurve ONE = constant(1.0);

    private final double[] times;
    private final Frame[] frames;
    private final boolean dynamic;

    private ScalarCurve(TreeMap<Double, Frame> keys) {
        this.times = new double[keys.size()];
        this.frames = new Frame[keys.size()];
        boolean hasDynamic = false;
        int i = 0;
        for (Map.Entry<Double, Frame> entry : keys.entrySet()) {
            times[i] = entry.getKey();
            Frame f = entry.getValue();
            frames[i++] = f;
            if (!f.isConstant()) hasDynamic = true;
        }
        this.dynamic = hasDynamic;
    }

    public static ScalarCurve constant(double value) {
        MolangExpression c = MolangExpression.constant(value);
        var keys = new TreeMap<Double, Frame>();
        keys.put(0.0, new Frame(c, c, false));
        return new ScalarCurve(keys);
    }

    public static ScalarCurve expression(String molang) {
        MolangExpression expr = MolangExpression.parse(molang);
        var keys = new TreeMap<Double, Frame>();
        keys.put(0.0, new Frame(expr, expr, false));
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
            MolangExpression c = MolangExpression.constant(v);
            keys.put(t == 0.0 ? 0.0 : t, new Frame(c, c, false));
        }
        return new ScalarCurve(keys);
    }

    public static ScalarCurve read(JsonElement json, double fallback) {
        TreeMap<Double, Frame> keys = new TreeMap<>();
        if (json == null || json.isJsonNull()) {
            MolangExpression c = MolangExpression.constant(fallback);
            keys.put(0.0, new Frame(c, c, false));
        } else if (json.isJsonPrimitive() && (json.getAsJsonPrimitive().isNumber() || json.getAsJsonPrimitive().isString())) {
            MolangExpression v = expr(json);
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
            if (keys.isEmpty()) {
                MolangExpression c = MolangExpression.constant(fallback);
                keys.put(0.0, new Frame(c, c, false));
            }
        } else {
            throw new IllegalArgumentException("Expected numeric/MoLang value or keyframe map for scalar curve");
        }
        return new ScalarCurve(keys);
    }

    private static Frame frame(JsonElement json) {
        if (!json.isJsonObject()) {
            MolangExpression v = expr(json);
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
        return new Frame(expr(pre), expr(post), mode.equals("catmullrom"));
    }

    private static MolangExpression expr(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) {
            throw new IllegalArgumentException("Expected numeric or MoLang scalar value");
        }
        var prim = element.getAsJsonPrimitive();
        if (prim.isNumber()) {
            double v = prim.getAsDouble();
            if (!Double.isFinite(v)) throw new IllegalArgumentException("Scalar value must be finite");
            return MolangExpression.constant(v);
        }
        if (prim.isString()) {
            String text = prim.getAsString();
            if (text.isBlank()) throw new IllegalArgumentException("MoLang scalar expression must not be blank");
            return MolangExpression.parse(text);
        }
        throw new IllegalArgumentException("Expected numeric or MoLang scalar value");
    }

    public boolean isDynamic() {
        return dynamic;
    }

    public double endTime() {
        return times[times.length - 1];
    }

    public double sample(double time) {
        return sample(time, dynamic ? MolangContext.atTime(time) : MolangContext.EMPTY);
    }

    public double sample(double time, MolangContext context) {
        MolangContext ctx = dynamic ? (context != null ? context.withTime(time) : MolangContext.atTime(time)) : MolangContext.EMPTY;
        int idx = Arrays.binarySearch(times, time);
        if (idx >= 0) return frames[idx].after.evaluate(ctx);
        int next = -idx - 1;
        if (next == 0) return frames[0].before.evaluate(ctx);
        if (next == times.length) return frames[next - 1].after.evaluate(ctx);
        int prev = next - 1;
        Frame a = frames[prev];
        Frame b = frames[next];
        double f = (time - times[prev]) / (times[next] - times[prev]);
        double aAfter = a.after.evaluate(ctx);
        double bBefore = b.before.evaluate(ctx);
        if (!b.spline) return aAfter + (bBefore - aAfter) * f;
        double p0 = prev > 0 ? frames[prev - 1].after.evaluate(ctx) : aAfter;
        double p3 = next + 1 < frames.length ? frames[next + 1].before.evaluate(ctx) : bBefore;
        double t2 = f * f;
        double t3 = t2 * f;
        return 0.5 * ((2.0 * aAfter)
                + (-p0 + bBefore) * f
                + (2.0 * p0 - 5.0 * aAfter + 4.0 * bBefore - p3) * t2
                + (-p0 + 3.0 * aAfter - 3.0 * bBefore + p3) * t3);
    }

    public double sampleClamped01(double time) {
        return Math.max(0.0, Math.min(1.0, sample(time)));
    }

    public double sampleClamped01(double time, MolangContext context) {
        return Math.max(0.0, Math.min(1.0, sample(time, context)));
    }
}
