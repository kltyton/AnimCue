package com.kltyton.interactiveanimation.scene.molang;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Built-in Bedrock / GeckoLib / PAL (MochaMathExtensions) / SBM / KBR {@code math.*} function library.
 * Trigonometric functions follow Bedrock MoLang convention (degrees).
 */
public final class MolangMath {
    private MolangMath() {}

    public static double evaluate(String normalizedName, double[] args, MolangContext ctx) {
        double custom = MolangRegistry.resolveCustomMath(normalizedName, args, ctx);
        if (Double.isFinite(custom)) return custom;

        return switch (normalizedName) {
            case "pi" -> Math.PI;
            case "abs" -> Math.abs(arg(args, 0));
            case "sin" -> Math.sin(Math.toRadians(arg(args, 0)));
            case "cos" -> Math.cos(Math.toRadians(arg(args, 0)));
            case "tan" -> Math.tan(Math.toRadians(arg(args, 0)));
            case "asin" -> Math.toDegrees(Math.asin(clamp(arg(args, 0), -1.0, 1.0)));
            case "acos" -> Math.toDegrees(Math.acos(clamp(arg(args, 0), -1.0, 1.0)));
            case "atan" -> Math.toDegrees(Math.atan(arg(args, 0)));
            case "atan2" -> Math.toDegrees(Math.atan2(arg(args, 0), arg(args, 1)));
            case "sin_rad" -> Math.sin(arg(args, 0));
            case "cos_rad" -> Math.cos(arg(args, 0));
            case "tan_rad" -> Math.tan(arg(args, 0));
            case "to_rad", "torad" -> Math.toRadians(arg(args, 0));
            case "to_deg", "todeg" -> Math.toDegrees(arg(args, 0));
            case "ceil" -> Math.ceil(arg(args, 0));
            case "floor" -> Math.floor(arg(args, 0));
            case "round" -> Math.rint(arg(args, 0));
            case "trunc" -> {
                double v = arg(args, 0);
                yield v < 0.0 ? Math.ceil(v) : Math.floor(v);
            }
            case "sign" -> Math.signum(arg(args, 0));
            case "copy_sign", "copysign" -> Math.copySign(arg(args, 0), arg(args, 1));
            case "min" -> args.length == 0 ? 0.0 : minAll(args);
            case "max" -> args.length == 0 ? 0.0 : maxAll(args);
            case "clamp" -> clamp(arg(args, 0), arg(args, 1), arg(args, 2));
            case "mod" -> {
                double d = arg(args, 1);
                yield Math.abs(d) < 1e-12 ? 0.0 : arg(args, 0) % d;
            }
            case "pow" -> safe(Math.pow(arg(args, 0), arg(args, 1)));
            case "sqrt" -> {
                double v = arg(args, 0);
                yield v <= 0.0 ? 0.0 : Math.sqrt(v);
            }
            case "exp" -> safe(Math.exp(arg(args, 0)));
            case "ln", "log" -> {
                double v = arg(args, 0);
                yield v <= 0.0 ? 0.0 : Math.log(v);
            }
            case "min_angle" -> wrapDegrees(arg(args, 0));
            case "lerp" -> {
                double a = arg(args, 0), b = arg(args, 1), t = arg(args, 2);
                yield a + (b - a) * t;
            }
            case "lerprotate" -> {
                double a = wrapDegrees(arg(args, 0));
                double b = wrapDegrees(arg(args, 1));
                double diff = wrapDegrees(b - a);
                yield a + diff * arg(args, 2);
            }
            case "hermite_blend" -> {
                double t = clamp(arg(args, 0), 0.0, 1.0);
                yield 3.0 * t * t - 2.0 * t * t * t;
            }
            case "in_range" -> {
                double v = arg(args, 0), lo = arg(args, 1), hi = arg(args, 2);
                yield (v >= lo && v <= hi) ? 1.0 : 0.0;
            }
            case "random" -> randomRange(arg(args, 0), arg(args, 1));
            case "random_integer" -> Math.floor(randomRange(arg(args, 0), arg(args, 1) + 1.0));
            case "die_roll" -> dieRoll(arg(args, 0), arg(args, 1), arg(args, 2), false);
            case "die_roll_integer" -> dieRoll(arg(args, 0), arg(args, 1), arg(args, 2), true);
            // PAL MochaMathExtensions / standard easing curves: ease_*(start, end, t) or ease_*(t)
            case "ease_in_quad" -> ease(args, t -> t * t);
            case "ease_out_quad" -> ease(args, t -> 1.0 - (1.0 - t) * (1.0 - t));
            case "ease_in_out_quad" -> ease(args, t -> t < 0.5 ? 2.0 * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 2.0) / 2.0);
            case "ease_in_cubic" -> ease(args, t -> t * t * t);
            case "ease_out_cubic" -> ease(args, t -> 1.0 - Math.pow(1.0 - t, 3.0));
            case "ease_in_out_cubic" -> ease(args, t -> t < 0.5 ? 4.0 * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 3.0) / 2.0);
            case "ease_in_quart" -> ease(args, t -> t * t * t * t);
            case "ease_out_quart" -> ease(args, t -> 1.0 - Math.pow(1.0 - t, 4.0));
            case "ease_in_out_quart" -> ease(args, t -> t < 0.5 ? 8.0 * t * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 4.0) / 2.0);
            case "ease_in_quint" -> ease(args, t -> t * t * t * t * t);
            case "ease_out_quint" -> ease(args, t -> 1.0 - Math.pow(1.0 - t, 5.0));
            case "ease_in_out_quint" -> ease(args, t -> t < 0.5 ? 16.0 * t * t * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 5.0) / 2.0);
            case "ease_in_sine" -> ease(args, t -> 1.0 - Math.cos(t * Math.PI * 0.5));
            case "ease_out_sine" -> ease(args, t -> Math.sin(t * Math.PI * 0.5));
            case "ease_in_out_sine" -> ease(args, t -> -(Math.cos(Math.PI * t) - 1.0) * 0.5);
            case "ease_in_expo" -> ease(args, t -> t <= 0.0 ? 0.0 : Math.pow(2.0, 10.0 * t - 10.0));
            case "ease_out_expo" -> ease(args, t -> t >= 1.0 ? 1.0 : 1.0 - Math.pow(2.0, -10.0 * t));
            case "ease_in_out_expo" -> ease(args, t -> t <= 0.0 ? 0.0 : (t >= 1.0 ? 1.0 : (t < 0.5
                    ? Math.pow(2.0, 20.0 * t - 10.0) * 0.5 : (2.0 - Math.pow(2.0, -20.0 * t + 10.0)) * 0.5)));
            case "ease_in_circ" -> ease(args, t -> 1.0 - Math.sqrt(Math.max(0.0, 1.0 - t * t)));
            case "ease_out_circ" -> ease(args, t -> Math.sqrt(Math.max(0.0, 1.0 - Math.pow(t - 1.0, 2.0))));
            case "ease_in_out_circ" -> ease(args, t -> t < 0.5
                    ? (1.0 - Math.sqrt(Math.max(0.0, 1.0 - Math.pow(2.0 * t, 2.0)))) * 0.5
                    : (Math.sqrt(Math.max(0.0, 1.0 - Math.pow(-2.0 * t + 2.0, 2.0))) + 1.0) * 0.5);
            case "ease_in_back" -> ease(args, t -> 2.70158 * t * t * t - 1.70158 * t * t);
            case "ease_out_back" -> ease(args, t -> 1.0 + 2.70158 * Math.pow(t - 1.0, 3.0) + 1.70158 * Math.pow(t - 1.0, 2.0));
            case "ease_in_out_back" -> ease(args, t -> {
                double c2 = 1.70158 * 1.525;
                return t < 0.5
                        ? (Math.pow(2.0 * t, 2.0) * ((c2 + 1.0) * 2.0 * t - c2)) * 0.5
                        : (Math.pow(2.0 * t - 2.0, 2.0) * ((c2 + 1.0) * (t * 2.0 - 2.0) + c2) + 2.0) * 0.5;
            });
            case "ease_out_bounce" -> ease(args, MolangMath::bounceOut);
            case "ease_in_bounce" -> ease(args, t -> 1.0 - bounceOut(1.0 - t));
            case "ease_in_out_bounce" -> ease(args, t -> t < 0.5
                    ? (1.0 - bounceOut(1.0 - 2.0 * t)) * 0.5
                    : (1.0 + bounceOut(2.0 * t - 1.0)) * 0.5);
            case "ease_in_elastic" -> ease(args, t -> t <= 0.0 ? 0.0 : (t >= 1.0 ? 1.0
                    : -Math.pow(2.0, 10.0 * t - 10.0) * Math.sin((t * 10.0 - 10.75) * (2.0 * Math.PI / 3.0))));
            case "ease_out_elastic" -> ease(args, t -> t <= 0.0 ? 0.0 : (t >= 1.0 ? 1.0
                    : Math.pow(2.0, -10.0 * t) * Math.sin((t * 10.0 - 0.75) * (2.0 * Math.PI / 3.0)) + 1.0));
            case "ease_in_out_elastic" -> ease(args, t -> {
                if (t <= 0.0) return 0.0;
                if (t >= 1.0) return 1.0;
                double c5 = (2.0 * Math.PI) / 4.5;
                return t < 0.5
                        ? -(Math.pow(2.0, 20.0 * t - 10.0) * Math.sin((20.0 * t - 11.125) * c5)) * 0.5
                        : (Math.pow(2.0, -20.0 * t + 10.0) * Math.sin((20.0 * t - 11.125) * c5)) * 0.5 + 1.0;
            });
            default -> 0.0;
        };
    }

    @FunctionalInterface
    private interface EaseFn {
        double apply(double t);
    }

    private static double ease(double[] args, EaseFn fn) {
        if (args.length >= 3) {
            double start = args[0], end = args[1], t = clamp(args[2], 0.0, 1.0);
            return start + (end - start) * fn.apply(t);
        }
        return fn.apply(clamp(arg(args, 0), 0.0, 1.0));
    }

    private static double bounceOut(double t) {
        if (t < 1.0 / 2.75) return 7.5625 * t * t;
        if (t < 2.0 / 2.75) {
            t -= 1.5 / 2.75;
            return 7.5625 * t * t + 0.75;
        }
        if (t < 2.5 / 2.75) {
            t -= 2.25 / 2.75;
            return 7.5625 * t * t + 0.9375;
        }
        t -= 2.625 / 2.75;
        return 7.5625 * t * t + 0.984375;
    }

    private static double arg(double[] args, int index) {
        return args != null && index < args.length && Double.isFinite(args[index]) ? args[index] : 0.0;
    }

    private static double minAll(double[] args) {
        double m = args[0];
        for (int i = 1; i < args.length; i++) m = Math.min(m, args[i]);
        return m;
    }

    private static double maxAll(double[] args) {
        double m = args[0];
        for (int i = 1; i < args.length; i++) m = Math.max(m, args[i]);
        return m;
    }

    private static double clamp(double v, double lo, double hi) {
        if (lo > hi) {
            double tmp = lo;
            lo = hi;
            hi = tmp;
        }
        return Math.max(lo, Math.min(hi, v));
    }

    private static double wrapDegrees(double deg) {
        double r = deg % 360.0;
        if (r >= 180.0) r -= 360.0;
        if (r < -180.0) r += 360.0;
        return r;
    }

    private static double randomRange(double a, double b) {
        double lo = Math.min(a, b);
        double hi = Math.max(a, b);
        if (hi - lo <= 1e-12) return lo;
        return ThreadLocalRandom.current().nextDouble(lo, hi);
    }

    private static double dieRoll(double countRaw, double low, double high, boolean integer) {
        int count = (int) Math.max(0, Math.min(64, Math.round(countRaw)));
        double sum = 0.0;
        for (int i = 0; i < count; i++) {
            double roll = randomRange(low, integer ? high + 1.0 : high);
            sum += integer ? Math.floor(roll) : roll;
        }
        return sum;
    }

    private static double safe(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }
}
