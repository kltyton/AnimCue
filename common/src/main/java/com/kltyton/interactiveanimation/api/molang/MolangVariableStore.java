package com.kltyton.interactiveanimation.api.molang;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe per-scene / per-role mutable store for MoLang {@code v.*} / {@code variable.*} values.
 * Variables written by {@code timeline} scripts, {@code pre_effect_script}, or Java API persist across frames.
 */
public final class MolangVariableStore {
    private final Map<String, Double> values = new ConcurrentHashMap<>();

    public static String normalizeName(String raw) {
        if (raw == null) return "";
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("variable.")) return key.substring("variable.".length());
        if (key.startsWith("v.")) return key.substring(2);
        return key;
    }

    public boolean has(String name) {
        String key = normalizeName(name);
        return !key.isEmpty() && values.containsKey(key);
    }

    public double get(String name) {
        return getOrDefault(name, 0.0);
    }

    public double getOrDefault(String name, double fallback) {
        String key = normalizeName(name);
        if (key.isEmpty()) return fallback;
        Double found = values.get(key);
        return found != null && Double.isFinite(found) ? found : fallback;
    }

    public Double getBoxed(String name) {
        String key = normalizeName(name);
        return key.isEmpty() ? null : values.get(key);
    }

    public void set(String name, double value) {
        String key = normalizeName(name);
        if (key.isEmpty()) return;
        values.put(key, Double.isFinite(value) ? value : 0.0);
    }

    public void setAll(Map<String, Double> entries) {
        if (entries == null || entries.isEmpty()) return;
        for (var entry : entries.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                set(entry.getKey(), entry.getValue());
            }
        }
    }

    public Map<String, Double> snapshot() {
        return Map.copyOf(values);
    }

    public void clear() {
        values.clear();
    }
}
