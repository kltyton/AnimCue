package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonElement;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.world.phys.Vec3;

/**
 * Bedrock 3-component vector curve supporting both static numeric keyframes (zero-allocation fast path)
 * and live MoLang string expressions (compatible with Bedrock, GeckoLib, PAL, SBM, and KBR syntax).
 * Rotation components retain their authored winding.
 */
public final class AnimationCurve {
    private record ExprVec(MolangExpression x, MolangExpression y, MolangExpression z, Vec3 constantVec) {
        static ExprVec constant(Vec3 v) {
            return new ExprVec(null, null, null, v);
        }

        static ExprVec of(MolangExpression x, MolangExpression y, MolangExpression z) {
            if (x.isConstant() && y.isConstant() && z.isConstant()) {
                return constant(new Vec3(x.constantValue(), y.constantValue(), z.constantValue()));
            }
            return new ExprVec(x, y, z, null);
        }

        boolean isConstant() {
            return constantVec != null;
        }

        Vec3 eval(MolangContext ctx) {
            if (constantVec != null) return constantVec;
            return new Vec3(x.evaluate(ctx), y.evaluate(ctx), z.evaluate(ctx));
        }
    }

    private record Frame(ExprVec before, ExprVec after, boolean spline) {
        boolean isConstant() {
            return before.isConstant() && after.isConstant();
        }
    }

    private final double[] times;
    private final Frame[] frames;
    private final boolean dynamic;

    private AnimationCurve(TreeMap<Double, Frame> keys) {
        times = new double[keys.size()];
        frames = new Frame[keys.size()];
        boolean hasDynamic = false;
        int index = 0;
        for (Map.Entry<Double, Frame> key : keys.entrySet()) {
            times[index] = key.getKey();
            Frame f = key.getValue();
            frames[index++] = f;
            if (!f.isConstant()) hasDynamic = true;
        }
        dynamic = hasDynamic;
    }

    public static AnimationCurve read(JsonElement json, Vec3 fallback) {
        TreeMap<Double, Frame> keys = new TreeMap<>();
        if (json == null || json.isJsonNull()) {
            ExprVec c = ExprVec.constant(fallback);
            keys.put(0.0, new Frame(c, c, false));
        } else if (json.isJsonObject() && isKeyframeObject(json.getAsJsonObject())) {
            keys.put(0.0, frame(json));
        } else if (json.isJsonObject()) {
            for (var entry : json.getAsJsonObject().entrySet()) {
                double time = Double.parseDouble(entry.getKey());
                if (!Double.isFinite(time) || time < 0 || keys.putIfAbsent(time == 0 ? 0 : time, frame(entry.getValue())) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate keyframe time " + entry.getKey());
                }
            }
            if (keys.isEmpty()) {
                ExprVec c = ExprVec.constant(fallback);
                keys.put(0.0, new Frame(c, c, false));
            }
        } else {
            ExprVec value = vector(json);
            keys.put(0.0, new Frame(value, value, false));
        }
        return new AnimationCurve(keys);
    }

    private static boolean isKeyframeObject(com.google.gson.JsonObject obj) {
        return obj.has("pre") || obj.has("post") || obj.has("vector");
    }

    private static Frame frame(JsonElement json) {
        if (!json.isJsonObject()) {
            ExprVec value = vector(json);
            return new Frame(value, value, false);
        }
        var key = json.getAsJsonObject();
        JsonElement pre = key.has("pre") ? key.get("pre") : (key.has("post") ? key.get("post") : key.get("vector"));
        JsonElement post = key.has("post") ? key.get("post") : pre;
        if (pre == null) throw new IllegalArgumentException("A keyframe requires pre, post, or vector");
        String interpolation = key.has("lerp_mode") ? key.get("lerp_mode").getAsString() : "linear";
        if (!interpolation.equals("linear") && !interpolation.equals("catmullrom")) {
            throw new IllegalArgumentException("Unknown Bedrock interpolation " + interpolation);
        }
        return new Frame(vector(pre), vector(post), interpolation.equals("catmullrom"));
    }

    private static ExprVec vector(JsonElement json) {
        if (json.isJsonPrimitive()) {
            MolangExpression scalar = component(json);
            return ExprVec.of(scalar, scalar, scalar);
        }
        if (!json.isJsonArray() || json.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException("Expected a 3-element Bedrock vector or scalar/MoLang value");
        }
        var array = json.getAsJsonArray();
        return ExprVec.of(component(array.get(0)), component(array.get(1)), component(array.get(2)));
    }

    private static MolangExpression component(JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) {
            throw new IllegalArgumentException("Expected a numeric or MoLang animation component");
        }
        var primitive = value.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            double number = primitive.getAsDouble();
            if (!Double.isFinite(number)) throw new IllegalArgumentException("Animation component must be finite");
            return MolangExpression.constant(number);
        }
        if (primitive.isString()) {
            String text = primitive.getAsString();
            if (text.isBlank()) throw new IllegalArgumentException("MoLang animation component must not be blank");
            return MolangExpression.parse(text);
        }
        throw new IllegalArgumentException("Expected a numeric or MoLang animation component");
    }

    public boolean isDynamic() {
        return dynamic;
    }

    public double endTime() {
        return times[times.length - 1];
    }

    public Vec3 sample(double time) {
        return sample(time, dynamic ? MolangContext.atTime(time) : MolangContext.EMPTY);
    }

    public Vec3 sample(double time, MolangContext context) {
        MolangContext ctx = dynamic ? (context != null ? context.withTime(time) : MolangContext.atTime(time)) : MolangContext.EMPTY;
        int index = Arrays.binarySearch(times, time);
        if (index >= 0) return frames[index].after.eval(ctx);
        int next = -index - 1;
        if (next == 0) return frames[0].before.eval(ctx);
        if (next == times.length) return frames[next - 1].after.eval(ctx);

        int previous = next - 1;
        Frame a = frames[previous];
        Frame b = frames[next];
        double fraction = (time - times[previous]) / (times[next] - times[previous]);
        Vec3 aAfter = a.after.eval(ctx);
        Vec3 bBefore = b.before.eval(ctx);
        if (!b.spline) return aAfter.lerp(bBefore, fraction);
        Vec3 p0 = previous > 0 ? frames[previous - 1].after.eval(ctx) : aAfter;
        Vec3 p3 = next + 1 < frames.length ? frames[next + 1].before.eval(ctx) : bBefore;
        return catmullRom(p0, aAfter, bBefore, p3, fraction);
    }

    private static Vec3 catmullRom(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double t) {
        Vec3 tangent = c.subtract(a);
        Vec3 quadratic = a.scale(2).subtract(b.scale(5)).add(c.scale(4)).subtract(d);
        Vec3 cubic = b.subtract(c).scale(3).add(d).subtract(a);
        return b.add(tangent.add(quadratic.add(cubic.scale(t)).scale(t)).scale(t * 0.5));
    }
}
