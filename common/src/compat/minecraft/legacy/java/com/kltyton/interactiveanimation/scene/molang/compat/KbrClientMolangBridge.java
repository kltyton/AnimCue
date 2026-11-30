package com.kltyton.interactiveanimation.scene.molang.compat;

import com.kltyton.bedrockruntime.client.particle.access.IMolangEntityState;
import com.kltyton.bedrockruntime.client.particle.api.MolangInstance;
import com.kltyton.bedrockruntime.client.particle.definition.molang.AnimationFrameContext;
import com.kltyton.bedrockruntime.client.particle.definition.molang.VariableTable;
import com.kltyton.bedrockruntime.client.particle.definition.molang.compiler.MolangQueries;
import com.kltyton.bedrockruntime.client.particle.definition.molang.compiler.value.Variable;
import com.kltyton.bedrockruntime.client.particle.runtime.ParticleEmitter;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Client-only zero-reflection KBR MoLang bridge for legacy targets (1.20.1 / 1.21.1). */
final class KbrClientMolangBridge {
    private static final ResourceLocation SCENE_ID = ResourceLocation.tryParse("interactive_animation:scene");

    private KbrClientMolangBridge() {}

    static double resolveQuery(String normalizedName, MolangContext ctx) {
        Entity entity = ctx.entity();
        if (entity instanceof IMolangEntityState state) {
            if ("has_target".equals(normalizedName) && state.kltyton_bedrock_runtime$targetStateKnown()) {
                return state.kltyton_bedrock_runtime$hasTarget() ? 1.0 : 0.0;
            }
            if ("is_in_love".equals(normalizedName) && state.kltyton_bedrock_runtime$loveStateKnown()) {
                return state.kltyton_bedrock_runtime$isInLove() ? 1.0 : 0.0;
            }
        }
        String key = MolangQueries.applyQueryAliases("query." + normalizedName);
        if (!MolangQueries.isExistingVariable(key)) {
            return Double.NaN;
        }
        Variable query = MolangQueries.getQueryFor(key);
        if (query == null) return Double.NaN;
        try (AnimationFrameContext ignored = AnimationFrameContext.enter(ctx.animTime())) {
            double result = query.get(new SceneMolangInstance(ctx));
            return Double.isFinite(result) ? result : Double.NaN;
        } catch (RuntimeException ignored) {
            return Double.NaN;
        }
    }

    static double readVariable(String normalizedName, MolangContext ctx) {
        Map<String, ?> vars = MolangQueries.getPublicActorVariables(ctx.entity());
        if (vars == null || vars.isEmpty()) return Double.NaN;
        String canonical = canonicalVariableKey(normalizedName);
        Object raw = vars.get(canonical);
        if (raw == null) raw = vars.get(normalizedName);
        if (raw == null) raw = vars.get("v." + normalizedName);
        if (raw instanceof Number number) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? d : Double.NaN;
        }
        if (raw instanceof Boolean bool) {
            return bool ? 1.0 : 0.0;
        }
        return Double.NaN;
    }

    static void writeVariable(String normalizedName, double value, MolangContext ctx) {
        MolangQueries.writePublicActorVariable(ctx.entity(), canonicalVariableKey(normalizedName), value);
    }

    private static String canonicalVariableKey(String normalizedName) {
        if (normalizedName.startsWith("variable.")) return normalizedName;
        if (normalizedName.startsWith("v.")) return "variable." + normalizedName.substring(2);
        return "variable." + normalizedName;
    }

    private static final class SceneMolangInstance implements MolangInstance {
        private final MolangContext ctx;
        private final VariableTable vars = new VariableTable(null);

        SceneMolangInstance(MolangContext ctx) {
            this.ctx = ctx;
        }

        @Override public VariableTable getVars() { return vars; }
        @Override public Map<String, ?> getMolangContext() { return ctx.contextValues(); }
        @Override public Level getLevel() { return ctx.level(); }
        @Override public float tickAge() { return (float) (ctx.animTime() * 20.0); }
        @Override public float tickLifetime() { return (float) Math.max(1.0, ctx.animLength() * 20.0); }
        @Override public double getRandom1() { return stableRandom(1); }
        @Override public double getRandom2() { return stableRandom(2); }
        @Override public double getRandom3() { return stableRandom(3); }
        @Override public double getRandom4() { return stableRandom(4); }
        @Override public ResourceLocation getIdentity() { return SCENE_ID; }
        @Override public Vec3 getPosition() {
            Entity e = ctx.entity();
            return e != null ? e.position() : Vec3.ZERO;
        }
        @Override public Entity getAttachedEntity() { return ctx.entity(); }
        @Override public float getInvTickRate() { return 0.05F; }
        @Override public ParticleEmitter getEmitter() { return null; }

        private double stableRandom(int salt) {
            int seed = ctx.entity() != null ? ctx.entity().getId() : 0;
            int h = (seed * 1103515245 + salt * 12345) & 0x7fffffff;
            return (h % 10000) / 10000.0;
        }
    }
}
