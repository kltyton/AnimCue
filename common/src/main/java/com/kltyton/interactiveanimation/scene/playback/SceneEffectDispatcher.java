package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneEffects;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Shared chronological sound and particle keyframe dispatcher with MoLang parameter & script evaluation. */
public final class SceneEffectDispatcher {
    private int soundIndex;
    private int particleIndex;

    public void reset() {
        soundIndex = 0;
        particleIndex = 0;
    }

    public void dispatch(Level level, SceneHandle handle, SceneDefinition definition, PlaybackOptions options,
                         boolean nativePlayback, double seconds, Supplier<Vec3> primaryPos, Entity primaryEntity,
                         Function<String, Vec3> rolePos, Function<String, Entity> roleEntity,
                         BooleanSupplier closed) {
        dispatch(level, handle, definition, options, nativePlayback, seconds, primaryPos, primaryEntity,
                rolePos, roleEntity, closed, null);
    }

    public void dispatch(Level level, SceneHandle handle, SceneDefinition definition, PlaybackOptions options,
                         boolean nativePlayback, double seconds, Supplier<Vec3> primaryPos, Entity primaryEntity,
                         Function<String, Vec3> rolePos, Function<String, Entity> roleEntity,
                         BooleanSupplier closed, MolangVariableStore variables) {
        var sounds = definition.sounds();
        while (soundIndex < sounds.size() && sounds.get(soundIndex).seconds() <= seconds) {
            var kf = sounds.get(soundIndex++);
            String role = kf.role();
            Entity source = role == null ? primaryEntity : roleEntity.apply(role);
            MolangContext mCtx = MolangContext.of(level, source, role, seconds, definition.length(), 0.0F, variables);
            if (!kf.script().isEmpty()) {
                try {
                    MolangExpression.parse(kf.script()).evaluate(mCtx);
                } catch (RuntimeException ignored) {}
            }
            if (kf.condition() != null && !kf.condition().evaluateBool(mCtx)) continue;
            Vec3 pos = role == null ? primaryPos.get() : rolePos.apply(role);
            if (options.sound() != null) {
                options.sound().accept(new PlaybackOptions.SoundKeyframe(handle, role, kf.effect(), kf.locator(), kf.seconds(), pos));
            } else if (!nativePlayback || role != null) {
                float vol = (float) Math.max(0.0, Math.min(16.0, kf.volume().evaluate(mCtx)));
                float pitch = (float) Math.max(0.05, Math.min(4.0, kf.pitch().evaluate(mCtx)));
                SceneEffects.playSound(level, source, pos, kf.effect(), vol, pitch);
            }
            if (closed.getAsBoolean()) return;
        }
        var particles = definition.particles();
        while (particleIndex < particles.size() && particles.get(particleIndex).seconds() <= seconds) {
            var kf = particles.get(particleIndex++);
            String role = kf.role();
            Entity source = role == null ? primaryEntity : roleEntity.apply(role);
            MolangContext mCtx = MolangContext.of(level, source, role, seconds, definition.length(), 0.0F, variables);
            if (!kf.script().isEmpty()) {
                try {
                    MolangExpression.parse(kf.script()).evaluate(mCtx);
                } catch (RuntimeException ignored) {}
            }
            if (kf.condition() != null && !kf.condition().evaluateBool(mCtx)) continue;
            Vec3 basePos = role == null ? primaryPos.get() : rolePos.apply(role);
            Vec3 pos = kf.offset() != null ? basePos.add(kf.offset().sample(seconds, mCtx)) : basePos;
            if (options.particle() != null) {
                options.particle().accept(new PlaybackOptions.ParticleKeyframe(handle, role, kf.effect(), kf.locator(), kf.script(), kf.seconds(), pos));
            } else if (!nativePlayback || role != null) {
                int count = (int) Math.max(1, Math.min(256, Math.round(kf.count().evaluate(mCtx))));
                double speed = Math.max(0.0, kf.speed().evaluate(mCtx));
                SceneEffects.spawnParticle(level, source, pos, kf.effect(), kf.script(), count, speed);
            }
            if (closed.getAsBoolean()) return;
        }
    }
}
