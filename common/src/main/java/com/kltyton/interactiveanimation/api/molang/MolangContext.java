package com.kltyton.interactiveanimation.api.molang;

import java.util.Collections;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Runtime evaluation context for AnimCue MoLang expressions across curves, IK weights,
 * timeline scripts, branch/FSM conditions, and effect keyframes.
 */
public final class MolangContext {
    public static final MolangContext EMPTY = new MolangContext(null, null, null, 0.0, 0.0, 0.0F, null, Map.of());

    private final Level level;
    private final Entity entity;
    private final String role;
    private final double animTime;
    private final double animLength;
    private final float partialTick;
    private final MolangVariableStore variables;
    private final Map<String, Double> contextValues;

    public MolangContext(Level level, Entity entity, String role, double animTime, double animLength,
                         float partialTick, MolangVariableStore variables, Map<String, Double> contextValues) {
        this.level = level != null ? level : (entity != null ? entity.level() : null);
        this.entity = entity;
        this.role = role;
        this.animTime = Double.isFinite(animTime) ? animTime : 0.0;
        this.animLength = Double.isFinite(animLength) ? Math.max(0.0, animLength) : 0.0;
        this.partialTick = Float.isFinite(partialTick) ? partialTick : 0.0F;
        this.variables = variables;
        this.contextValues = contextValues == null || contextValues.isEmpty()
                ? Map.of() : Collections.unmodifiableMap(contextValues);
    }

    public static MolangContext atTime(double seconds) {
        return new MolangContext(null, null, null, seconds, 0.0, 0.0F, null, Map.of());
    }

    public static MolangContext of(Level level, Entity entity, String role, double animTime,
                                   double animLength, float partialTick, MolangVariableStore variables) {
        return new MolangContext(level, entity, role, animTime, animLength, partialTick, variables, Map.of());
    }

    public MolangContext withTime(double newAnimTime) {
        if (Math.abs(newAnimTime - animTime) < 1e-12) return this;
        return new MolangContext(level, entity, role, newAnimTime, animLength, partialTick, variables, contextValues);
    }

    public MolangContext withEntity(Entity newEntity, String newRole) {
        return new MolangContext(level != null ? level : (newEntity != null ? newEntity.level() : null),
                newEntity, newRole, animTime, animLength, partialTick, variables, contextValues);
    }

    public Level level() { return level; }
    public Entity entity() { return entity; }
    public String role() { return role; }
    public double animTime() { return animTime; }
    public double animLength() { return animLength; }
    public float partialTick() { return partialTick; }
    public MolangVariableStore variables() { return variables; }
    public Map<String, Double> contextValues() { return contextValues; }

    public double readContextValue(String normalizedName) {
        if (normalizedName == null || normalizedName.isEmpty()) return 0.0;
        Double found = contextValues.get(normalizedName);
        if (found != null && Double.isFinite(found)) return found;
        return switch (normalizedName) {
            case "anim_time" -> animTime;
            case "anim_length", "scene_length" -> animLength;
            case "partial_tick", "frame_alpha" -> partialTick;
            default -> 0.0;
        };
    }
}
