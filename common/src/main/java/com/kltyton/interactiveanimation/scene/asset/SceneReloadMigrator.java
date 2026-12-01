package com.kltyton.interactiveanimation.scene.asset;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Live scene definition hot-reload analyzer and safe migration planner (A19).
 *
 * <p>When a resource pack or packaged scene file reloads while scenes are running, evaluates whether
 * an active scene can migrate cleanly in place (preserving elapsed time, participant bindings,
 * leases, and {@code MolangVariableStore}) or must abort safely because its role signature changed.</p>
 */
public final class SceneReloadMigrator {
    private SceneReloadMigrator() {}

    public enum Compatibility {
        /** Definition reference or key parameters are unchanged. */
        UNCHANGED,
        /** Role order and names match; bone tracks, curves, length, markers, effects, and branches can hot-swap live. */
        MIGRATABLE,
        /** Scene was removed or participant role topology changed incompatibly; scene must stop cleanly. */
        INCOMPATIBLE
    }

    public record Plan(Compatibility compatibility,
                       SceneDefinition targetDefinition,
                       double migratedSeconds,
                       int migratedMarkerIndex,
                       boolean shouldFinishImmediately,
                       String reason) {
        public boolean canMigrateInPlace() {
            return compatibility == Compatibility.UNCHANGED || compatibility == Compatibility.MIGRATABLE;
        }
    }

    /**
     * Evaluates migration compatibility from {@code previous} to {@code updated} at {@code currentSeconds}.
     */
    public static Plan plan(SceneDefinition previous, SceneDefinition updated, double currentSeconds) {
        Objects.requireNonNull(previous, "previous");
        double clampedNow = Double.isFinite(currentSeconds) ? Math.max(0.0, currentSeconds) : 0.0;
        if (updated == null) {
            return new Plan(Compatibility.INCOMPATIBLE, null, clampedNow, 0, false,
                    "Scene definition removed during reload: " + previous.id());
        }
        if (previous == updated) {
            return new Plan(Compatibility.UNCHANGED, updated, Math.min(clampedNow, updated.length()),
                    advanceMarkerIndex(updated, clampedNow), false, "Definition unchanged");
        }
        List<String> prevRoles = roleSignature(previous);
        List<String> nextRoles = roleSignature(updated);
        if (!prevRoles.equals(nextRoles)) {
            return new Plan(Compatibility.INCOMPATIBLE, updated, clampedNow, 0, false,
                    "Role topology changed from " + prevRoles + " to " + nextRoles);
        }
        double targetTime = Math.min(clampedNow, updated.length());
        boolean finishNow = clampedNow >= updated.length() && updated.length() > 0.0;
        int nextMarkerIdx = advanceMarkerIndex(updated, targetTime);
        return new Plan(Compatibility.MIGRATABLE, updated, targetTime, nextMarkerIdx, finishNow,
                "Compatible role topology; migrated live at t=" + String.format(java.util.Locale.ROOT, "%.3f", targetTime) + "s");
    }

    private static List<String> roleSignature(SceneDefinition def) {
        List<String> roles = new ArrayList<>(def.participants().size());
        for (var p : def.participants()) {
            roles.add(p.role() + ":" + (p.root() != null ? "R" : "N"));
        }
        return roles;
    }

    private static int advanceMarkerIndex(SceneDefinition def, double currentSeconds) {
        int idx = 0;
        var markers = def.markers();
        while (idx < markers.size() && markers.get(idx).seconds() <= currentSeconds + 1e-6) {
            idx++;
        }
        return idx;
    }
}
