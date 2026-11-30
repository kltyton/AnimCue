package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.asset.SceneAssets;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import com.kltyton.interactiveanimation.scene.terrain.TerrainProfile;
import com.kltyton.interactiveanimation.scene.terrain.TerrainSensor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Dynamic scene matcher that scores and selects the best interactive scene from a candidate pool
 * based on participant types, body proportions, relative sector, distance, elevation, and 3D terrain.
 */
public final class SceneMatcher {
    private SceneMatcher() {}

    public enum RelativeSector {
        ANY,
        FRONT,
        BACK,
        LEFT,
        RIGHT;

        public static RelativeSector parse(String name) {
            if (name == null || name.isBlank()) return ANY;
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }

        public static RelativeSector classify(Vec3 actorPos, Vec3 targetPos, float targetYaw) {
            Vec3 toActor = actorPos.subtract(targetPos);
            double horiz = Math.hypot(toActor.x, toActor.z);
            if (horiz < 1e-5) return FRONT;
            double rad = Math.toRadians(targetYaw);
            // Target forward = (-sin(yaw), cos(yaw)), left = (+cos(yaw), +sin(yaw))
            double fwd = (-Math.sin(rad) * toActor.x + Math.cos(rad) * toActor.z) / horiz;
            double left = (Math.cos(rad) * toActor.x + Math.sin(rad) * toActor.z) / horiz;
            if (Math.abs(fwd) >= Math.abs(left)) {
                return fwd >= 0.0 ? FRONT : BACK;
            }
            return left >= 0.0 ? LEFT : RIGHT;
        }
    }

    public enum EnvironmentTag {
        ON_GROUND,
        IN_AIR,
        IN_WATER,
        WALL_BEHIND_TARGET,
        WALL_AHEAD,
        LEDGE_AHEAD,
        CLEAR_CEILING,
        NO_HAZARD;

        public static EnvironmentTag parse(String name) {
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Range(double min, double max) {
        public static final Range UNBOUNDED = new Range(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);

        public Range {
            if (Double.isNaN(min) || Double.isNaN(max) || max < min) {
                throw new IllegalArgumentException("Invalid range [" + min + ", " + max + "]");
            }
        }

        public boolean contains(double value) {
            return value >= min - 1e-6 && value <= max + 1e-6;
        }

        /** Scores how close {@code value} is to the center of a finite range in [0, 1]. */
        public double centerAffinity(double value) {
            if (!contains(value)) return 0.0;
            if (!Double.isFinite(min) || !Double.isFinite(max)) return 0.5;
            double span = max - min;
            if (span <= 1e-6) return 1.0;
            double mid = (min + max) * 0.5;
            return Math.max(0.0, 1.0 - Math.abs(value - mid) / (span * 0.5));
        }
    }

    public record Criteria(Set<String> targetEntityIds, Range distance, Range elevationDelta,
                           Range targetHeight, Range targetWidth, Range scaleRatio,
                           RelativeSector sector, Set<EnvironmentTag> requiredEnvironment,
                           Set<EnvironmentTag> forbiddenEnvironment, double minCeilingClearance,
                           Predicate<Context> customPredicate) {
        public static final Criteria ANY = new Criteria(
                Set.of(), Range.UNBOUNDED, Range.UNBOUNDED, Range.UNBOUNDED, Range.UNBOUNDED, Range.UNBOUNDED,
                RelativeSector.ANY, Set.of(), Set.of(), 0.0, null);

        public Criteria {
            targetEntityIds = Set.copyOf(targetEntityIds == null ? Set.of() : targetEntityIds);
            distance = distance == null ? Range.UNBOUNDED : distance;
            elevationDelta = elevationDelta == null ? Range.UNBOUNDED : elevationDelta;
            targetHeight = targetHeight == null ? Range.UNBOUNDED : targetHeight;
            targetWidth = targetWidth == null ? Range.UNBOUNDED : targetWidth;
            scaleRatio = scaleRatio == null ? Range.UNBOUNDED : scaleRatio;
            sector = sector == null ? RelativeSector.ANY : sector;
            requiredEnvironment = Set.copyOf(requiredEnvironment == null ? Set.of() : requiredEnvironment);
            forbiddenEnvironment = Set.copyOf(forbiddenEnvironment == null ? Set.of() : forbiddenEnvironment);
            if (!Double.isFinite(minCeilingClearance) || minCeilingClearance < 0.0) {
                throw new IllegalArgumentException("Invalid minCeilingClearance");
            }
        }

        public Criteria withTargetEntities(Set<String> ids) {
            return new Criteria(ids, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria withDistance(double min, double max) {
            return new Criteria(targetEntityIds, new Range(min, max), elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria withElevationDelta(double min, double max) {
            return new Criteria(targetEntityIds, distance, new Range(min, max), targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria withTargetHeight(double min, double max) {
            return new Criteria(targetEntityIds, distance, elevationDelta, new Range(min, max), targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria withScaleRatio(double min, double max) {
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, new Range(min, max),
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria withSector(RelativeSector nextSector) {
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    nextSector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria requireEnvironment(EnvironmentTag... tags) {
            var next = EnumSet.noneOf(EnvironmentTag.class);
            next.addAll(requiredEnvironment);
            for (EnvironmentTag t : tags) next.add(Objects.requireNonNull(t, "tag"));
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, next, forbiddenEnvironment, minCeilingClearance, customPredicate);
        }

        public Criteria forbidEnvironment(EnvironmentTag... tags) {
            var next = EnumSet.noneOf(EnvironmentTag.class);
            next.addAll(forbiddenEnvironment);
            for (EnvironmentTag t : tags) next.add(Objects.requireNonNull(t, "tag"));
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, next, minCeilingClearance, customPredicate);
        }

        public Criteria withMinCeiling(double clearance) {
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, clearance, customPredicate);
        }

        public Criteria withPredicate(Predicate<Context> predicate) {
            return new Criteria(targetEntityIds, distance, elevationDelta, targetHeight, targetWidth, scaleRatio,
                    sector, requiredEnvironment, forbiddenEnvironment, minCeilingClearance, predicate);
        }
    }

    public record Candidate(SceneId scene, Criteria criteria, int priority, double weight) {
        public Candidate {
            Objects.requireNonNull(scene, "scene");
            criteria = criteria == null ? Criteria.ANY : criteria;
            if (!Double.isFinite(weight) || weight <= 0.0) throw new IllegalArgumentException("weight must be > 0");
        }

        public static Candidate of(SceneId scene, Criteria criteria) {
            return new Candidate(scene, criteria, 0, 1.0);
        }

        public static Candidate of(SceneId scene, Criteria criteria, int priority, double weight) {
            return new Candidate(scene, criteria, priority, weight);
        }
    }

    /** Complete observable match context (usable both in-world and in headless tests). */
    public record Context(Entity actor, Entity target, String targetEntityId,
                          Vec3 actorPos, float actorYaw, Vec3 targetPos, float targetYaw,
                          TargetAnchor.TargetMetrics actorMetrics, TargetAnchor.TargetMetrics targetMetrics,
                          TerrainProfile actorTerrain, TerrainProfile targetTerrain) {
        public double horizontalDistance() {
            return Math.hypot(targetPos.x - actorPos.x, targetPos.z - actorPos.z);
        }

        public double elevationDelta() {
            return targetPos.y - actorPos.y;
        }

        public double relativeScaleRatio() {
            double actorH = Math.max(0.1, actorMetrics.height());
            return targetMetrics.height() / actorH;
        }

        public RelativeSector relativeSector() {
            return RelativeSector.classify(actorPos, targetPos, targetYaw);
        }

        public Set<EnvironmentTag> environmentTags() {
            var tags = EnumSet.noneOf(EnvironmentTag.class);
            TerrainProfile at = actorTerrain == null ? TerrainProfile.FLAT_OPEN : actorTerrain;
            TerrainProfile tt = targetTerrain == null ? TerrainProfile.FLAT_OPEN : targetTerrain;
            if (!at.inAir()) tags.add(EnvironmentTag.ON_GROUND);
            if (at.inAir()) tags.add(EnvironmentTag.IN_AIR);
            if (at.inWater() || tt.inWater()) tags.add(EnvironmentTag.IN_WATER);
            if (tt.wallBehind(1.5)) tags.add(EnvironmentTag.WALL_BEHIND_TARGET);
            if (at.wallAhead(1.8)) tags.add(EnvironmentTag.WALL_AHEAD);
            if (at.ledgeAhead(2.0) || tt.ledgeAhead(2.0)) tags.add(EnvironmentTag.LEDGE_AHEAD);
            if (at.hasCeilingClearance(2.4) && tt.hasCeilingClearance(2.4)) tags.add(EnvironmentTag.CLEAR_CEILING);
            if (!at.hazardous() && !tt.hazardous()) tags.add(EnvironmentTag.NO_HAZARD);
            return tags;
        }
    }

    public record Result(Candidate candidate, double score, float recommendedYaw, Set<EnvironmentTag> environment) {
        public SceneId sceneId() {
            return candidate.scene();
        }
    }

    /** Builds match candidates directly from registered server scene assets that declare a JSON {@code match} block. */
    public static List<Candidate> fromRegisteredAssets(List<SceneId> sceneIds) {
        if (sceneIds == null || sceneIds.isEmpty()) return List.of();
        var list = new ArrayList<Candidate>(sceneIds.size());
        for (SceneId id : sceneIds) {
            SceneDefinition def = SceneAssets.server(id);
            if (def.matchCriteria() != null) {
                list.add(new Candidate(id, def.matchCriteria(), def.matchPriority(), def.matchWeight()));
            } else {
                list.add(Candidate.of(id, Criteria.ANY));
            }
        }
        return list;
    }

    public static Optional<Result> select(ServerLevel level, Entity actor, Entity target, List<Candidate> candidates) {
        Context ctx = captureContext(level, actor, target);
        return select(ctx, candidates);
    }

    public static Context captureContext(ServerLevel level, Entity actor, Entity target) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(target, "target");
        String targetId = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
        var actorMetrics = metricsOf(actor);
        var targetMetrics = metricsOf(target);
        TerrainProfile actorTerrain = TerrainSensor.probe(level, actor, actor.position(), actor.getYRot());
        TerrainProfile targetTerrain = TerrainSensor.probe(level, target, target.position(), target.getYRot());
        return new Context(actor, target, targetId,
                actor.position(), actor.getYRot(), target.position(), target.getYRot(),
                actorMetrics, targetMetrics, actorTerrain, targetTerrain);
    }

    public static Optional<Result> select(Context context, List<Candidate> candidates) {
        List<Result> ranked = selectAll(context, candidates);
        return ranked.isEmpty() ? Optional.empty() : Optional.of(ranked.get(0));
    }

    public static List<Result> selectAll(Context context, List<Candidate> candidates) {
        Objects.requireNonNull(context, "context");
        if (candidates == null || candidates.isEmpty()) return List.of();
        Set<EnvironmentTag> env = context.environmentTags();
        double dist = context.horizontalDistance();
        double elev = context.elevationDelta();
        double height = context.targetMetrics().height();
        double width = context.targetMetrics().width();
        double ratio = context.relativeScaleRatio();
        RelativeSector actualSector = context.relativeSector();
        double minCeiling = Math.min(
                context.actorTerrain() == null ? Double.POSITIVE_INFINITY : context.actorTerrain().ceilingClearance(),
                context.targetTerrain() == null ? Double.POSITIVE_INFINITY : context.targetTerrain().ceilingClearance());
        float recommendedYaw = computeAimYaw(context.actorPos(), context.targetPos(), context.actorYaw());

        var matches = new ArrayList<Result>();
        for (Candidate c : candidates) {
            Criteria cr = c.criteria();
            if (!cr.targetEntityIds().isEmpty() && (context.targetEntityId() == null || !cr.targetEntityIds().contains(context.targetEntityId()))) {
                continue;
            }
            if (!cr.distance().contains(dist)) continue;
            if (!cr.elevationDelta().contains(elev)) continue;
            if (!cr.targetHeight().contains(height)) continue;
            if (!cr.targetWidth().contains(width)) continue;
            if (!cr.scaleRatio().contains(ratio)) continue;
            if (cr.sector() != RelativeSector.ANY && cr.sector() != actualSector) continue;
            if (!env.containsAll(cr.requiredEnvironment())) continue;
            boolean forbiddenHit = false;
            for (EnvironmentTag f : cr.forbiddenEnvironment()) {
                if (env.contains(f)) {
                    forbiddenHit = true;
                    break;
                }
            }
            if (forbiddenHit) continue;
            if (cr.minCeilingClearance() > 0.0 && minCeiling < cr.minCeilingClearance()) continue;
            if (cr.customPredicate() != null && !cr.customPredicate().test(context)) continue;

            // Deterministic specificity + affinity score:
            double score = c.priority() * 100.0;
            score += cr.distance().centerAffinity(dist) * 20.0;
            score += cr.targetHeight().centerAffinity(height) * 10.0;
            score += cr.scaleRatio().centerAffinity(ratio) * 10.0;
            score += cr.sector() != RelativeSector.ANY ? 15.0 : 0.0;
            score += cr.requiredEnvironment().size() * 12.0;
            score += cr.targetEntityIds().isEmpty() ? 0.0 : 8.0;
            score *= c.weight();
            matches.add(new Result(c, score, recommendedYaw, Set.copyOf(env)));
        }
        matches.sort(Comparator.comparingDouble(Result::score).reversed());
        return matches;
    }

    private static float computeAimYaw(Vec3 from, Vec3 to, float fallback) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        if (dx * dx + dz * dz < 1e-6) return fallback;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static TargetAnchor.TargetMetrics metricsOf(Entity entity) {
        double scale = EntityMetricsCompat.entityScale(entity);
        return new TargetAnchor.TargetMetrics(
                Math.max(0.2, entity.getBbWidth()),
                Math.max(0.2, entity.getBbHeight()),
                Math.max(0.1, entity.getEyeHeight()),
                scale,
                0.08);
    }
}
