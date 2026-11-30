package com.kltyton.interactiveanimation.api.molang;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;

/**
 * Public zero-reflection MoLang extension registry & external engine bridge SPI.
 * <p>
 * Third-party mods can register custom {@code query.*} / {@code q.*} queries, parameterized query functions,
 * custom {@code math.*} functions, or full ecosystem {@link MolangBridge} implementations (such as GeckoLib,
 * Kltyton Bedrock Runtime, SimpleBedrockModel, and PlayerAnimationLib + extensions).
 */
public final class MolangRegistry {
    @FunctionalInterface
    public interface MolangFunction {
        double apply(double[] args, MolangContext context);
    }

    /** Optional zero-reflection bridge delegating queries & actor variables to an installed ecosystem MoLang engine. */
    public interface MolangBridge {
        String modId();

        default int priority() {
            return 0;
        }

        /**
         * Resolves a query value ({@code normalizedName} has {@code q.} / {@code query.} stripped and lowercased),
         * or returns {@link Double#NaN} if this bridge does not handle the query for the current context.
         */
        default double resolveQuery(String normalizedName, double[] args, MolangContext context) {
            return Double.NaN;
        }

        /** Reads an external actor/engine variable ({@code v.} / {@code variable.} stripped), or {@link Double#NaN} if absent. */
        default double readVariable(String normalizedName, MolangContext context) {
            return Double.NaN;
        }

        /** Propagates a variable write ({@code v.foo = expr}) back into the external engine if supported. */
        default void writeVariable(String normalizedName, double value, MolangContext context) {}

        /** Optional custom math function resolver, returning {@link Double#NaN} if unhandled. */
        default double evaluateMathFunction(String normalizedName, double[] args, MolangContext context) {
            return Double.NaN;
        }
    }

    private static final Map<String, ToDoubleFunction<MolangContext>> QUERIES = new ConcurrentHashMap<>();
    private static final Map<String, MolangFunction> QUERY_FUNCTIONS = new ConcurrentHashMap<>();
    private static final Map<String, MolangFunction> MATH_FUNCTIONS = new ConcurrentHashMap<>();
    private static final List<MolangBridge> BRIDGES = new CopyOnWriteArrayList<>();

    private MolangRegistry() {}

    public static String normalizeQueryName(String raw) {
        if (raw == null) return "";
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("query.")) return key.substring("query.".length());
        if (key.startsWith("q.")) return key.substring(2);
        return key;
    }

    public static String normalizeMathName(String raw) {
        if (raw == null) return "";
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("math.")) return key.substring("math.".length());
        return key;
    }

    public static void registerQuery(String name, ToDoubleFunction<MolangContext> provider) {
        Objects.requireNonNull(provider, "provider");
        String key = normalizeQueryName(name);
        if (key.isEmpty()) throw new IllegalArgumentException("Query name must not be blank");
        QUERIES.put(key, provider);
    }

    public static void registerQueryFunction(String name, MolangFunction function) {
        Objects.requireNonNull(function, "function");
        String key = normalizeQueryName(name);
        if (key.isEmpty()) throw new IllegalArgumentException("Query function name must not be blank");
        QUERY_FUNCTIONS.put(key, function);
    }

    public static void registerMathFunction(String name, MolangFunction function) {
        Objects.requireNonNull(function, "function");
        String key = normalizeMathName(name);
        if (key.isEmpty()) throw new IllegalArgumentException("Math function name must not be blank");
        MATH_FUNCTIONS.put(key, function);
    }

    public static void registerBridge(MolangBridge bridge) {
        Objects.requireNonNull(bridge, "bridge");
        BRIDGES.removeIf(existing -> existing.modId().equals(bridge.modId()));
        BRIDGES.add(bridge);
        BRIDGES.sort(Comparator.comparingInt(MolangBridge::priority).reversed());
    }

    public static List<MolangBridge> bridges() {
        return List.copyOf(BRIDGES);
    }

    /**
     * Resolves explicit SPI queries ({@link #registerQuery} / {@link #registerQueryFunction}) and high-priority
     * override bridges ({@code priority >= 100}); returns {@link Double#NaN} if unhandled.
     */
    public static double resolveRegisteredQuery(String normalizedName, double[] args, MolangContext ctx) {
        double[] safeArgs = args == null ? new double[0] : args;
        if (safeArgs.length > 0) {
            MolangFunction fn = QUERY_FUNCTIONS.get(normalizedName);
            if (fn != null) {
                double v = fn.apply(safeArgs, ctx);
                if (Double.isFinite(v)) return v;
            }
        }
        ToDoubleFunction<MolangContext> direct = QUERIES.get(normalizedName);
        if (direct != null) {
            double v = direct.applyAsDouble(ctx);
            if (Double.isFinite(v)) return v;
        }
        MolangFunction zeroArgFn = QUERY_FUNCTIONS.get(normalizedName);
        if (zeroArgFn != null) {
            double v = zeroArgFn.apply(safeArgs, ctx);
            if (Double.isFinite(v)) return v;
        }
        for (MolangBridge bridge : BRIDGES) {
            if (bridge.priority() < 100) break;
            try {
                double v = bridge.resolveQuery(normalizedName, safeArgs, ctx);
                if (Double.isFinite(v)) return v;
            } catch (LinkageError | RuntimeException ignored) {}
        }
        return Double.NaN;
    }

    /** Resolves fallback ecosystem bridge queries ({@code priority < 100}); returns {@link Double#NaN} if unhandled. */
    public static double resolveFallbackBridgeQuery(String normalizedName, double[] args, MolangContext ctx) {
        double[] safeArgs = args == null ? new double[0] : args;
        for (MolangBridge bridge : BRIDGES) {
            if (bridge.priority() >= 100) continue;
            try {
                double v = bridge.resolveQuery(normalizedName, safeArgs, ctx);
                if (Double.isFinite(v)) return v;
            } catch (LinkageError | RuntimeException ignored) {}
        }
        return Double.NaN;
    }

    /** Resolves custom registered query/function or external bridge query; returns {@link Double#NaN} if unhandled. */
    public static double resolveCustomOrBridgeQuery(String normalizedName, double[] args, MolangContext ctx) {
        double direct = resolveRegisteredQuery(normalizedName, args, ctx);
        if (Double.isFinite(direct)) return direct;
        return resolveFallbackBridgeQuery(normalizedName, args, ctx);
    }

    /** Reads a variable from external bridges when not present in the local scene store. */
    public static double readBridgeVariable(String normalizedName, MolangContext ctx) {
        for (MolangBridge bridge : BRIDGES) {
            try {
                double v = bridge.readVariable(normalizedName, ctx);
                if (Double.isFinite(v)) return v;
            } catch (LinkageError | RuntimeException ignored) {}
        }
        return Double.NaN;
    }

    /** Propagates a variable write into all registered external bridges. */
    public static void writeBridgeVariable(String normalizedName, double value, MolangContext ctx) {
        for (MolangBridge bridge : BRIDGES) {
            try {
                bridge.writeVariable(normalizedName, value, ctx);
            } catch (LinkageError | RuntimeException ignored) {}
        }
    }

    /** Evaluates custom registered math functions or bridge math extensions; returns {@link Double#NaN} if unhandled. */
    public static double resolveCustomMath(String normalizedName, double[] args, MolangContext ctx) {
        MolangFunction fn = MATH_FUNCTIONS.get(normalizedName);
        if (fn != null) {
            double v = fn.apply(args == null ? new double[0] : args, ctx);
            if (Double.isFinite(v)) return v;
        }
        for (MolangBridge bridge : BRIDGES) {
            try {
                double v = bridge.evaluateMathFunction(normalizedName, args == null ? new double[0] : args, ctx);
                if (Double.isFinite(v)) return v;
            } catch (LinkageError | RuntimeException ignored) {}
        }
        return Double.NaN;
    }
}
