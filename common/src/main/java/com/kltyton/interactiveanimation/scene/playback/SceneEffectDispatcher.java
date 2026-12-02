package com.kltyton.interactiveanimation.scene.playback;

import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneDiagnostics;
import com.kltyton.interactiveanimation.api.SceneEffects;
import com.kltyton.interactiveanimation.api.SceneEvents;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.event.AuthoritativeEventLedger;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Shared chronological sound and particle keyframe dispatcher with MoLang parameter/script
 * evaluation and authoritative idempotent event deduplication (A02/C14).
 */
public final class SceneEffectDispatcher {
    private int soundIndex;
    private int particleIndex;

    public void reset() {
        soundIndex = 0;
        particleIndex = 0;
    }

    public void seek(SceneDefinition definition, double seconds) {
        soundIndex = 0;
        var sounds = definition.sounds();
        while (soundIndex < sounds.size() && sounds.get(soundIndex).seconds() <= seconds + 1e-6) {
            soundIndex++;
        }
        particleIndex = 0;
        var particles = definition.particles();
        while (particleIndex < particles.size() && particles.get(particleIndex).seconds() <= seconds + 1e-6) {
            particleIndex++;
        }
    }

    public void dispatch(Level level, SceneHandle handle, SceneDefinition definition, PlaybackOptions options,
                         boolean nativePlayback, double seconds, Supplier<Vec3> primaryPos, Entity primaryEntity,
                         Function<String, Vec3> rolePos, Function<String, Entity> roleEntity,
                         BooleanSupplier closed) {
        dispatch(level, handle, definition, options, nativePlayback, seconds, primaryPos, primaryEntity,
                rolePos, roleEntity, closed, null, null);
    }

    public void dispatch(Level level, SceneHandle handle, SceneDefinition definition, PlaybackOptions options,
                         boolean nativePlayback, double seconds, Supplier<Vec3> primaryPos, Entity primaryEntity,
                         Function<String, Vec3> rolePos, Function<String, Entity> roleEntity,
                         BooleanSupplier closed, MolangVariableStore variables) {
        dispatch(level, handle, definition, options, nativePlayback, seconds, primaryPos, primaryEntity,
                rolePos, roleEntity, closed, variables, null);
    }

    public void dispatch(Level level, SceneHandle handle, SceneDefinition definition, PlaybackOptions options,
                         boolean nativePlayback, double seconds, Supplier<Vec3> primaryPos, Entity primaryEntity,
                         Function<String, Vec3> rolePos, Function<String, Entity> roleEntity,
                         BooleanSupplier closed, MolangVariableStore variables,
                         AuthoritativeEventLedger ledger) {
        var sounds = definition.sounds();
        while (soundIndex < sounds.size() && sounds.get(soundIndex).seconds() <= seconds) {
            int idx = soundIndex++;
            var kf = sounds.get(idx);
            if (ledger != null) {
                boolean claimed = ledger.tryClaim(AuthoritativeEventLedger.CueKind.SOUND, idx, kf.seconds());
                SceneDiagnostics.recordAuthoritativeEvent(claimed);
                if (!claimed) continue;
            }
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
            if (ledger != null && level != null) {
                SceneEvents.emit(SceneEvents.Type.SOUND_FIRED, handle, level.getGameTime(), kf.seconds(), kf.effect());
            }
            if (closed.getAsBoolean()) return;
        }
        var particles = definition.particles();
        while (particleIndex < particles.size() && particles.get(particleIndex).seconds() <= seconds) {
            int idx = particleIndex++;
            var kf = particles.get(idx);
            if (ledger != null) {
                boolean claimed = ledger.tryClaim(AuthoritativeEventLedger.CueKind.PARTICLE, idx, kf.seconds());
                SceneDiagnostics.recordAuthoritativeEvent(claimed);
                if (!claimed) continue;
            }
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
                SceneEffects.spawnParticle(level, handle, source, pos, kf.effect(), kf.locator(), kf.script(),
                        kf.seconds(), count, speed);
            }
            if (ledger != null && level != null) {
                SceneEvents.emit(SceneEvents.Type.PARTICLE_FIRED, handle, level.getGameTime(), kf.seconds(), kf.effect());
            }
            if (closed.getAsBoolean()) return;
        }
    }
}
