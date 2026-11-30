package com.kltyton.interactiveanimation.scene.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneMatcher;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

public final class SceneReader {
    public static final String SECTION = "interactive_animation:interactions";
    public static final int MAX_PARTICIPANTS = 64;

    private SceneReader() {}

    public static Map<SceneId, SceneDefinition> read(String file, Reader input) {
        try {
            JsonElement document = JsonParser.parseReader(input);
            return document.isJsonObject() ? read(file, document.getAsJsonObject()) : Map.of();
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid interaction animation " + file + ": " + error.getMessage(), error);
        }
    }

    private static Map<SceneId, SceneDefinition> read(String file, JsonObject document) {
        Map<SceneId, SceneDefinition> scenes = new LinkedHashMap<>();
        if (!document.has(SECTION)) return scenes;

        JsonObject animations = document.getAsJsonObject("animations");
        if (animations == null) throw new IllegalArgumentException("Missing animations object");
        for (var entry : document.getAsJsonObject(SECTION).entrySet()) {
            SceneId id = new SceneId(file, entry.getKey());
            JsonObject primary = animations.getAsJsonObject(id.animation());
            if (primary == null) throw new IllegalArgumentException("No primary animation " + id.animation());
            scenes.put(id, parse(id, primary, entry.getValue().getAsJsonObject()));
        }
        return scenes;
    }

    private static SceneDefinition parse(SceneId id, JsonObject primary, JsonObject extension) {
        var participants = new ArrayList<SceneDefinition.Participant>();
        var roles = new HashSet<String>();
        var list = extension.getAsJsonArray("participants");
        if (list == null || list.isEmpty() || list.size() > MAX_PARTICIPANTS) {
            throw new IllegalArgumentException("Expected 1 to " + MAX_PARTICIPANTS + " participants in " + id.animation());
        }
        double length = lastBoneTime(primary.getAsJsonObject("bones"));
        var sounds = new ArrayList<SceneDefinition.SoundKeyframe>();
        var particles = new ArrayList<SceneDefinition.ParticleKeyframe>();
        length = Math.max(length, readEffects(primary, null, sounds, particles));

        var anchors = readAnchors(optionalObject(extension, "anchors"));
        var blend = readBlend(optionalObject(extension, "blend"));
        var sockets = readSockets(optionalObject(extension, "sockets"));
        var props = readProps(optionalArray(extension, "props"));
        var stateMachine = readStateMachine(id, optionalObject(extension, "state_machine"));
        JsonObject matchObj = optionalObject(extension, "match");
        SceneMatcher.Criteria matchCriteria = readMatchCriteria(matchObj);
        int matchPriority = matchObj != null ? (int) Math.round(optionalDouble(matchObj, "priority", 0.0)) : 0;
        double matchWeight = matchObj != null ? optionalDouble(matchObj, "weight", 1.0) : 1.0;

        for (JsonElement entry : list) {
            JsonObject participant = entry.getAsJsonObject();
            String role = string(participant, "role");
            if (!roles.add(role)) throw new IllegalArgumentException("Repeated participant role " + role);
            String kind = participant.has("type") ? string(participant, "type") : "model";
            String asset = string(participant, "id");
            var bones = new LinkedHashMap<String, BoneTrack>();
            if (participant.has("bones")) {
                for (var entryBone : participant.getAsJsonObject("bones").entrySet()) {
                    try {
                        bones.put(entryBone.getKey(), BoneTrack.read(entryBone.getValue().getAsJsonObject()));
                    } catch (RuntimeException error) {
                        throw new IllegalArgumentException("Invalid track for role " + role + " bone " + entryBone.getKey(), error);
                    }
                }
            }
            BoneTrack rootTrack = bones.remove(BoneTrack.ROOT);
            if (rootTrack != null) length = Math.max(length, rootTrack.endTime());
            for (BoneTrack track : bones.values()) length = Math.max(length, track.endTime());
            length = Math.max(length, readEffects(participant, role, sounds, particles));

            var warpWindows = readMotionWarping(optionalArray(participant, "motion_warping"), role);
            for (var w : warpWindows) length = Math.max(length, w.endSeconds());
            var ikSpecs = readIkConstraints(optionalArray(participant, "ik"), role);
            for (var ik : ikSpecs) length = Math.max(length, ik.weight().endTime());

            participants.add(new SceneDefinition.Participant(role,
                    SceneDefinition.AssetKind.valueOf(kind.toUpperCase(Locale.ROOT)), asset, rootTrack, bones,
                    warpWindows, ikSpecs));
        }

        var markers = new ArrayList<SceneDefinition.Marker>();
        JsonObject timeline = primary.getAsJsonObject("timeline");
        if (timeline != null) {
            for (var marker : timeline.entrySet()) {
                double seconds = time(marker.getKey());
                if (marker.getValue().isJsonArray()) {
                    for (var instruction : marker.getValue().getAsJsonArray()) addMarker(markers, seconds, instruction);
                } else addMarker(markers, seconds, marker.getValue());
                length = Math.max(length, seconds);
            }
            markers.sort(Comparator.comparingDouble(SceneDefinition.Marker::seconds));
        }
        sounds.sort(Comparator.comparingDouble(SceneDefinition.SoundKeyframe::seconds));
        particles.sort(Comparator.comparingDouble(SceneDefinition.ParticleKeyframe::seconds));

        var branches = readBranches(optionalArray(extension, "branches"));
        for (var branch : branches) {
            if (branch.trigger() == SceneBranch.Trigger.WINDOW) {
                length = Math.max(length, branch.endSeconds());
            }
        }

        var camera = extension.getAsJsonObject("camera");
        BoneTrack cameraTrack = camera == null ? null : BoneTrack.read(camera);
        if (cameraTrack != null) length = Math.max(length, cameraTrack.endTime());
        if (primary.has("animation_length")) {
            double authoredLength = time(primary.get("animation_length").getAsString());
            if (length > authoredLength + 0.00001) throw new IllegalArgumentException("A track or marker exceeds animation_length");
            length = authoredLength;
        }
        return new SceneDefinition(id, length, primary, participants, markers, sounds, particles, cameraTrack,
                anchors, branches, blend, matchCriteria, matchPriority, matchWeight, stateMachine, sockets, props);
    }

    private static Map<String, TargetAnchor.Spec> readAnchors(JsonObject section) {
        if (section == null || section.size() == 0) return Map.of();
        var result = new LinkedHashMap<String, TargetAnchor.Spec>();
        for (var entry : section.entrySet()) {
            String id = entry.getKey();
            if (id.isBlank()) throw new IllegalArgumentException("Anchor key must not be blank");
            if (!entry.getValue().isJsonObject()) {
                throw new IllegalArgumentException("Expected object for anchor " + id);
            }
            JsonObject obj = entry.getValue().getAsJsonObject();
            String role = optionalString(obj, "role");
            String bone = optionalString(obj, "bone");
            String socket = optionalString(obj, "socket");
            Vec3 offset = obj.has("offset") ? readVec3(obj.get("offset"), "anchor offset") : Vec3.ZERO;
            TargetAnchor.SemanticPoint semantic = obj.has("semantic")
                    ? TargetAnchor.SemanticPoint.parse(string(obj, "semantic")) : null;
            TargetAnchor.SemanticPoint fallback = obj.has("fallback")
                    ? TargetAnchor.SemanticPoint.parse(string(obj, "fallback"))
                    : (semantic != null ? semantic : TargetAnchor.SemanticPoint.CHEST);
            boolean clearance = optionalBoolean(obj, "clearance", false);
            double margin = optionalDouble(obj, "margin", 0.08);
            boolean groundSnap = optionalBoolean(obj, "ground_snap", false);
            Vec3 explicitPos = obj.has("position") ? readVec3(obj.get("position"), "anchor position") : null;
            Float explicitYaw = obj.has("yaw") ? (float) finiteNumber(obj.get("yaw"), "anchor yaw") : null;
            if (explicitPos == null && role.isEmpty()) {
                throw new IllegalArgumentException("Anchor " + id + " requires either role or explicit position");
            }
            result.put(id, new TargetAnchor.Spec(
                    id,
                    role.isEmpty() ? null : role,
                    bone.isEmpty() ? null : bone,
                    offset,
                    semantic,
                    fallback,
                    clearance,
                    margin,
                    groundSnap,
                    explicitPos,
                    explicitYaw,
                    socket.isEmpty() ? null : socket));
        }
        return result;
    }

    private static List<MotionWarp.Window> readMotionWarping(JsonArray array, String role) {
        if (array == null || array.isEmpty()) return List.of();
        var result = new ArrayList<MotionWarp.Window>(array.size());
        var ids = new HashSet<String>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("Expected object in motion_warping for " + role);
            JsonObject obj = element.getAsJsonObject();
            String id = string(obj, "id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate motion_warping id " + id + " for " + role);
            double start = finiteNumber(obj.get("start"), "motion_warping.start");
            double end = finiteNumber(obj.get("end"), "motion_warping.end");
            String target = string(obj, "target");
            MotionWarp.Mode mode = MotionWarp.Mode.parse(optionalString(obj, "mode"));
            MotionWarp.AxisMask axes = MotionWarp.AxisMask.parse(optionalString(obj, "axes"));
            boolean warpYaw = optionalBoolean(obj, "warp_yaw", true);
            boolean arcWeighted = optionalBoolean(obj, "arc_length_weighted", true);
            double maxDist = optionalDouble(obj, "max_distance", MotionWarp.Window.DEFAULT_MAX_DISTANCE);
            double maxStep = optionalDouble(obj, "max_step", MotionWarp.Window.DEFAULT_MAX_STEP);
            double minScale = optionalDouble(obj, "min_scale", MotionWarp.Window.DEFAULT_MIN_SCALE);
            double maxScale = optionalDouble(obj, "max_scale", MotionWarp.Window.DEFAULT_MAX_SCALE);
            MotionWarp.CollisionPolicy collision = MotionWarp.CollisionPolicy.parse(optionalString(obj, "collision"));
            SceneBlend.Curve easing = SceneBlend.Curve.parse(optionalString(obj, "easing"));
            boolean alignToSlope = optionalBoolean(obj, "align_to_slope", false);
            var syncPoints = new ArrayList<MotionWarp.SyncPoint>();
            JsonArray spArr = optionalArray(obj, "sync_points");
            if (spArr != null) {
                for (JsonElement spEl : spArr) {
                    if (!spEl.isJsonObject()) throw new IllegalArgumentException("Expected object in sync_points for " + id);
                    JsonObject spObj = spEl.getAsJsonObject();
                    double spTime = finiteNumber(spObj.get("time"), "sync_point.time");
                    String spTarget = string(spObj, "target");
                    Vec3 spOffset = spObj.has("offset") ? readVec3(spObj.get("offset"), "sync_point.offset") : Vec3.ZERO;
                    boolean spYaw = optionalBoolean(spObj, "align_yaw", true);
                    boolean spSlope = optionalBoolean(spObj, "align_to_slope", false);
                    syncPoints.add(new MotionWarp.SyncPoint(spTime, spTarget, spOffset, spYaw, spSlope));
                }
            }
            result.add(new MotionWarp.Window(id, start, end, target, mode, axes, warpYaw, arcWeighted,
                    maxDist, maxStep, minScale, maxScale, collision, easing, syncPoints, alignToSlope));
        }
        result.sort(Comparator.comparingDouble(MotionWarp.Window::startSeconds));
        return result;
    }

    private static Map<String, SceneSocket.Spec> readSockets(JsonObject section) {
        if (section == null || section.size() == 0) return Map.of();
        var map = new LinkedHashMap<String, SceneSocket.Spec>();
        for (var entry : section.entrySet()) {
            String id = entry.getKey();
            if (!entry.getValue().isJsonObject()) throw new IllegalArgumentException("Expected object for socket " + id);
            JsonObject obj = entry.getValue().getAsJsonObject();
            String role = string(obj, "role");
            String bone = optionalString(obj, "bone");
            Vec3 offset = obj.has("offset") ? readVec3(obj.get("offset"), "socket.offset") : Vec3.ZERO;
            Vec3 rot = obj.has("rotation") ? readVec3(obj.get("rotation"), "socket.rotation") : Vec3.ZERO;
            map.put(id, new SceneSocket.Spec(id, role, bone.isEmpty() ? null : bone, offset, rot));
        }
        return map;
    }

    private static List<SceneDefinition.PropBlueprint> readProps(JsonArray array) {
        if (array == null || array.isEmpty()) return List.of();
        var list = new ArrayList<SceneDefinition.PropBlueprint>(array.size());
        var ids = new HashSet<String>();
        for (JsonElement el : array) {
            if (!el.isJsonObject()) throw new IllegalArgumentException("Expected object in props");
            JsonObject obj = el.getAsJsonObject();
            String id = string(obj, "id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate prop id " + id);
            String kindStr = optionalString(obj, "type");
            SceneDefinition.AssetKind kind = kindStr.isEmpty()
                    ? SceneDefinition.AssetKind.ITEM
                    : SceneDefinition.AssetKind.valueOf(kindStr.toUpperCase(Locale.ROOT));
            String assetId = string(obj, "asset");
            String attachRole = string(obj, "attach_role");
            String attachSocket = optionalString(obj, "attach_socket");
            if (attachSocket.isEmpty()) attachSocket = "right_hand";
            Vec3 offset = obj.has("offset") ? readVec3(obj.get("offset"), "prop.offset") : Vec3.ZERO;
            Vec3 rot = obj.has("rotation") ? readVec3(obj.get("rotation"), "prop.rotation") : Vec3.ZERO;
            Vec3 scale = obj.has("scale") ? readVec3(obj.get("scale"), "prop.scale") : new Vec3(1.0, 1.0, 1.0);
            list.add(new SceneDefinition.PropBlueprint(id, kind, assetId, attachRole, attachSocket, offset, rot, scale));
        }
        return list;
    }

    private static SceneMatcher.Criteria readMatchCriteria(JsonObject obj) {
        if (obj == null || obj.size() == 0) return null;
        Set<String> targetEntities = new HashSet<>();
        JsonArray entitiesArr = optionalArray(obj, "target_entities");
        if (entitiesArr != null) {
            for (JsonElement el : entitiesArr) targetEntities.add(el.getAsString());
        }
        SceneMatcher.Range distance = readRange(optionalArray(obj, "distance"));
        SceneMatcher.Range elevation = readRange(optionalArray(obj, "elevation_delta"));
        SceneMatcher.Range targetHeight = readRange(optionalArray(obj, "target_height"));
        SceneMatcher.Range targetWidth = readRange(optionalArray(obj, "target_width"));
        SceneMatcher.Range scaleRatio = readRange(optionalArray(obj, "scale_ratio"));
        SceneMatcher.RelativeSector sector = SceneMatcher.RelativeSector.parse(optionalString(obj, "sector"));
        Set<SceneMatcher.EnvironmentTag> requiredEnv = EnumSet.noneOf(SceneMatcher.EnvironmentTag.class);
        JsonArray reqArr = optionalArray(obj, "require_environment");
        if (reqArr != null) {
            for (JsonElement el : reqArr) requiredEnv.add(SceneMatcher.EnvironmentTag.parse(el.getAsString()));
        }
        Set<SceneMatcher.EnvironmentTag> forbiddenEnv = EnumSet.noneOf(SceneMatcher.EnvironmentTag.class);
        JsonArray forbArr = optionalArray(obj, "forbid_environment");
        if (forbArr != null) {
            for (JsonElement el : forbArr) forbiddenEnv.add(SceneMatcher.EnvironmentTag.parse(el.getAsString()));
        }
        double minCeiling = optionalDouble(obj, "min_ceiling_clearance", 0.0);
        return new SceneMatcher.Criteria(targetEntities, distance, elevation, targetHeight, targetWidth, scaleRatio,
                sector, requiredEnv, forbiddenEnv, minCeiling, null);
    }

    private static SceneMatcher.Range readRange(JsonArray arr) {
        if (arr == null || arr.size() != 2) return SceneMatcher.Range.UNBOUNDED;
        return new SceneMatcher.Range(finiteNumber(arr.get(0), "range.min"), finiteNumber(arr.get(1), "range.max"));
    }

    private static SceneStateMachine.Definition readStateMachine(SceneId owner, JsonObject obj) {
        if (obj == null || obj.size() == 0) return null;
        String initial = string(obj, "initial_state");
        JsonObject statesObj = optionalObject(obj, "states");
        if (statesObj == null || statesObj.size() == 0) {
            throw new IllegalArgumentException("state_machine requires non-empty states object");
        }
        var states = new LinkedHashMap<String, SceneStateMachine.StateNode>();
        for (var entry : statesObj.entrySet()) {
            String name = entry.getKey();
            if (!entry.getValue().isJsonObject()) throw new IllegalArgumentException("Expected object for state " + name);
            JsonObject st = entry.getValue().getAsJsonObject();
            String sceneRef = optionalString(st, "scene");
            SceneId stateScene = sceneRef.isEmpty() ? owner
                    : (sceneRef.contains("#")
                        ? new SceneId(sceneRef.substring(0, sceneRef.indexOf('#')), sceneRef.substring(sceneRef.indexOf('#') + 1))
                        : new SceneId(owner.file(), sceneRef));
            SceneStateMachine.PlaybackMode mode = SceneStateMachine.PlaybackMode.parse(optionalString(st, "playback_mode"));
            int maxLoops = (int) Math.round(optionalDouble(st, "max_loops", 0.0));
            double maxDuration = optionalDouble(st, "max_duration", 0.0);

            var qtes = new ArrayList<SceneStateMachine.QteWindow>();
            JsonArray qteArr = optionalArray(st, "qte_windows");
            if (qteArr != null) {
                for (JsonElement qEl : qteArr) {
                    JsonObject qObj = qEl.getAsJsonObject();
                    qtes.add(new SceneStateMachine.QteWindow(
                            string(qObj, "id"),
                            string(qObj, "input_key"),
                            SceneStateMachine.QteMode.parse(optionalString(qObj, "mode")),
                            finiteNumber(qObj.get("start"), "qte.start"),
                            finiteNumber(qObj.get("end"), "qte.end"),
                            optionalDouble(qObj, "target_value", 1.0),
                            optionalString(qObj, "success_state"),
                            optionalString(qObj, "fail_state"),
                            optionalDouble(qObj, "crossfade_seconds", 0.15),
                            SceneBlend.Curve.parse(optionalString(qObj, "curve"))));
                }
            }

            var transitions = new ArrayList<SceneStateMachine.Transition>();
            JsonArray trArr = optionalArray(st, "transitions");
            if (trArr != null) {
                for (JsonElement trEl : trArr) {
                    JsonObject trObj = trEl.getAsJsonObject();
                    transitions.add(new SceneStateMachine.Transition(
                            SceneStateMachine.TransitionTrigger.parse(string(trObj, "trigger")),
                            optionalString(trObj, "marker"),
                            optionalDouble(trObj, "start", 0.0),
                            optionalDouble(trObj, "end", 0.0),
                            optionalString(trObj, "condition"),
                            optionalString(trObj, "target_state"),
                            optionalDouble(trObj, "crossfade_seconds", 0.15),
                            SceneBlend.Curve.parse(optionalString(trObj, "curve")),
                            optionalBoolean(trObj, "push_stack", false),
                            optionalBoolean(trObj, "pop_stack", false)));
                }
            }
            states.put(name, new SceneStateMachine.StateNode(name, stateScene, mode, maxLoops, maxDuration, qtes, transitions));
        }
        return new SceneStateMachine.Definition(initial, states);
    }

    private static List<IkConstraint.Spec> readIkConstraints(JsonArray array, String role) {
        if (array == null || array.isEmpty()) return List.of();
        var result = new ArrayList<IkConstraint.Spec>(array.size());
        var ids = new HashSet<String>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("Expected object in ik for " + role);
            JsonObject obj = element.getAsJsonObject();
            String id = string(obj, "id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate ik id " + id + " for " + role);
            IkConstraint.Type type = IkConstraint.Type.parse(optionalString(obj, "type"));
            JsonArray chainArr = optionalArray(obj, "chain");
            if (chainArr == null || chainArr.isEmpty()) {
                throw new IllegalArgumentException("IK constraint " + id + " requires non-empty chain");
            }
            var chain = new ArrayList<String>(chainArr.size());
            for (JsonElement item : chainArr) {
                if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString() || item.getAsString().isBlank()) {
                    throw new IllegalArgumentException("IK chain bone must be a non-empty string in " + id);
                }
                chain.add(item.getAsString());
            }
            var chainWeights = new ArrayList<Double>();
            JsonArray weightsArr = optionalArray(obj, "weights");
            if (weightsArr != null) {
                for (JsonElement item : weightsArr) chainWeights.add(finiteNumber(item, "ik.weights"));
            }
            String target = string(obj, "target");
            Vec3 effectorOffset = obj.has("effector_offset") ? readVec3(obj.get("effector_offset"), "ik.effector_offset") : Vec3.ZERO;
            Vec3 poleHint = obj.has("pole_hint") ? readVec3(obj.get("pole_hint"), "ik.pole_hint") : new Vec3(0.0, -0.35, -1.0);
            ScalarCurve weight = ScalarCurve.read(obj.get("weight"), 1.0);
            double maxReachRatio = optionalDouble(obj, "max_reach_ratio", 0.998);
            double softZoneRatio = optionalDouble(obj, "soft_zone_ratio", 0.92);
            double minAngleDeg = optionalDouble(obj, "min_angle", 0.0);
            double maxAngleDeg = optionalDouble(obj, "max_angle", 155.0);
            double maxYawDeg = optionalDouble(obj, "max_yaw", 75.0);
            double maxPitchDeg = optionalDouble(obj, "max_pitch", 60.0);
            int maxIterations = (int) Math.round(optionalDouble(obj, "max_iterations", type == IkConstraint.Type.FABRIK ? 8.0 : 1.0));
            result.add(new IkConstraint.Spec(id, type, chain, chainWeights, target, effectorOffset, poleHint,
                    weight, maxReachRatio, softZoneRatio, minAngleDeg, maxAngleDeg, maxYawDeg, maxPitchDeg, maxIterations));
        }
        return result;
    }

    private static List<SceneBranch.Rule> readBranches(JsonArray array) {
        if (array == null || array.isEmpty()) return List.of();
        var result = new ArrayList<SceneBranch.Rule>(array.size());
        var ids = new HashSet<String>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("Expected object in branches");
            JsonObject obj = element.getAsJsonObject();
            String id = string(obj, "id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate branch id " + id);
            SceneBranch.Trigger trigger = SceneBranch.Trigger.parse(optionalString(obj, "trigger"));
            String marker = optionalString(obj, "marker");
            double start = optionalDouble(obj, "start", 0.0);
            double end = optionalDouble(obj, "end", start);
            String condition = string(obj, "condition");
            String target = string(obj, "target");
            double blendSeconds = optionalDouble(obj, "blend_seconds", 0.0);
            int priority = (int) Math.round(optionalDouble(obj, "priority", 0.0));
            boolean inheritBindings = optionalBoolean(obj, "inherit_bindings", true);
            boolean inheritWarpTargets = optionalBoolean(obj, "inherit_warp_targets", true);
            result.add(new SceneBranch.Rule(id, trigger, marker, start, end, condition, target,
                    blendSeconds, priority, inheritBindings, inheritWarpTargets));
        }
        result.sort(Comparator.comparingInt(SceneBranch.Rule::priority).reversed());
        return result;
    }

    private static SceneBlend.Config readBlend(JsonObject section) {
        if (section == null || section.size() == 0) return SceneBlend.Config.NONE;
        SceneBlend.Phase in = readBlendPhase(optionalObject(section, "in"));
        JsonObject outObj = optionalObject(section, "out");
        SceneBlend.Phase out = readBlendPhase(outObj);
        SceneBlend.OutMode outMode = outObj != null
                ? SceneBlend.OutMode.parse(optionalString(outObj, "mode"))
                : SceneBlend.OutMode.parse(optionalString(section, "out_mode"));
        return new SceneBlend.Config(in, out, outMode);
    }

    private static SceneBlend.Phase readBlendPhase(JsonObject obj) {
        if (obj == null || obj.size() == 0) return SceneBlend.Phase.NONE;
        double seconds = optionalDouble(obj, "seconds", 0.0);
        SceneBlend.Curve curve = SceneBlend.Curve.parse(optionalString(obj, "curve"));
        boolean root = optionalBoolean(obj, "root", true);
        boolean bones = optionalBoolean(obj, "bones", true);
        boolean camera = optionalBoolean(obj, "camera", true);
        return new SceneBlend.Phase(seconds, curve, root, bones, camera);
    }

    private static double readEffects(JsonObject source, String role,
                                      ArrayList<SceneDefinition.SoundKeyframe> sounds,
                                      ArrayList<SceneDefinition.ParticleKeyframe> particles) {
        double max = readEffectSection(optionalObject(source, "sound_effects"), "sound_effects", (seconds, item) -> {
            sounds.add(parseSoundEffect(item, role, seconds));
        });
        return Math.max(max, readEffectSection(optionalObject(source, "particle_effects"), "particle_effects", (seconds, item) -> {
            particles.add(parseParticleEffect(item, role, seconds));
        }));
    }

    @FunctionalInterface
    private interface EffectConsumer {
        void accept(double seconds, JsonElement item);
    }

    private static double readEffectSection(JsonObject section, String name, EffectConsumer consumer) {
        if (section == null) return 0;
        double max = 0;
        for (var entry : section.entrySet()) {
            double seconds = time(entry.getKey());
            JsonElement payload = entry.getValue();
            boolean any = false;
            if (payload.isJsonArray()) {
                for (JsonElement item : payload.getAsJsonArray()) {
                    consumer.accept(seconds, item);
                    any = true;
                }
            } else {
                consumer.accept(seconds, payload);
                any = true;
            }
            if (any) max = Math.max(max, seconds);
        }
        return max;
    }

    private static SceneDefinition.SoundKeyframe parseSoundEffect(JsonElement item, String role, double seconds) {
        if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
            String effect = item.getAsString();
            if (effect.isBlank()) throw new IllegalArgumentException("Expected a nonempty effect in sound_effects at " + seconds);
            return new SceneDefinition.SoundKeyframe(seconds, role, effect, "");
        }
        if (!item.isJsonObject()) {
            throw new IllegalArgumentException("Expected string or object in sound_effects at " + seconds);
        }
        JsonObject object = item.getAsJsonObject();
        String effect = string(object, "effect");
        String locator = optionalString(object, "locator");
        String script = optionalString(object, "pre_effect_script");
        if (script.isEmpty()) script = optionalString(object, "script");
        var volume = optionalMolang(object, "volume", com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE);
        var pitch = optionalMolang(object, "pitch", com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE);
        var condition = optionalMolang(object, "condition", null);
        return new SceneDefinition.SoundKeyframe(seconds, role, effect, locator, volume, pitch, condition, script);
    }

    private static SceneDefinition.ParticleKeyframe parseParticleEffect(JsonElement item, String role, double seconds) {
        if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
            String effect = item.getAsString();
            if (effect.isBlank()) throw new IllegalArgumentException("Expected a nonempty effect in particle_effects at " + seconds);
            return new SceneDefinition.ParticleKeyframe(seconds, role, effect, "", "");
        }
        if (!item.isJsonObject()) {
            throw new IllegalArgumentException("Expected string or object in particle_effects at " + seconds);
        }
        JsonObject object = item.getAsJsonObject();
        String effect = string(object, "effect");
        String locator = optionalString(object, "locator");
        String script = optionalString(object, "pre_effect_script");
        if (script.isEmpty()) script = optionalString(object, "script");
        var count = optionalMolang(object, "count", com.kltyton.interactiveanimation.scene.molang.MolangExpression.ONE);
        var speed = optionalMolang(object, "speed", com.kltyton.interactiveanimation.scene.molang.MolangExpression.ZERO);
        AnimationCurve offset = object.has("offset") && !object.get("offset").isJsonNull()
                ? AnimationCurve.read(object.get("offset"), Vec3.ZERO) : null;
        var condition = optionalMolang(object, "condition", null);
        return new SceneDefinition.ParticleKeyframe(seconds, role, effect, locator, script, count, speed, offset, condition);
    }

    private static com.kltyton.interactiveanimation.scene.molang.MolangExpression optionalMolang(
            JsonObject object, String name, com.kltyton.interactiveanimation.scene.molang.MolangExpression fallback) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return fallback;
        if (!field.isJsonPrimitive()) {
            throw new IllegalArgumentException("Expected number or MoLang string for " + name);
        }
        var prim = field.getAsJsonPrimitive();
        if (prim.isNumber()) {
            return com.kltyton.interactiveanimation.scene.molang.MolangExpression.constant(prim.getAsDouble());
        }
        if (prim.isString()) {
            String raw = prim.getAsString().trim();
            if (raw.isEmpty()) return fallback;
            return com.kltyton.interactiveanimation.scene.molang.MolangExpression.parse(
                    com.kltyton.interactiveanimation.scene.molang.MolangExpression.stripMolangPrefix(raw));
        }
        throw new IllegalArgumentException("Expected number or MoLang string for " + name);
    }

    private static JsonObject optionalObject(JsonObject object, String name) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return null;
        if (!field.isJsonObject()) {
            throw new IllegalArgumentException("Expected object for " + name);
        }
        return field.getAsJsonObject();
    }

    private static JsonArray optionalArray(JsonObject object, String name) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return null;
        if (!field.isJsonArray()) {
            throw new IllegalArgumentException("Expected array for " + name);
        }
        return field.getAsJsonArray();
    }

    private static String optionalString(JsonObject object, String name) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return "";
        if (!field.isJsonPrimitive() || !field.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected string for " + name);
        }
        return field.getAsString();
    }

    private static boolean optionalBoolean(JsonObject object, String name, boolean fallback) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return fallback;
        if (!field.isJsonPrimitive() || !field.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Expected boolean for " + name);
        }
        return field.getAsBoolean();
    }

    private static double optionalDouble(JsonObject object, String name, double fallback) {
        JsonElement field = object.get(name);
        if (field == null || field.isJsonNull()) return fallback;
        return finiteNumber(field, name);
    }

    private static double finiteNumber(JsonElement element, String name) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected numeric value for " + name);
        }
        double value = element.getAsDouble();
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Expected finite number for " + name);
        return value;
    }

    private static Vec3 readVec3(JsonElement element, String name) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException("Expected 3-element numeric array for " + name);
        }
        JsonArray arr = element.getAsJsonArray();
        return new Vec3(
                finiteNumber(arr.get(0), name + "[0]"),
                finiteNumber(arr.get(1), name + "[1]"),
                finiteNumber(arr.get(2), name + "[2]"));
    }

    private static void addMarker(ArrayList<SceneDefinition.Marker> markers, double seconds, JsonElement instruction) {
        if (!instruction.isJsonPrimitive() || !instruction.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Timeline instruction must be text at " + seconds);
        }
        markers.add(new SceneDefinition.Marker(seconds, instruction.getAsString()));
    }

    private static double lastBoneTime(JsonObject bones) {
        if (bones == null) return 0;
        double max = 0;
        for (var bone : bones.entrySet()) {
            for (var channel : bone.getValue().getAsJsonObject().entrySet()) {
                if (!channel.getValue().isJsonObject()) continue;
                for (String key : channel.getValue().getAsJsonObject().keySet()) {
                    try {
                        double seconds = Double.parseDouble(key);
                        if (seconds >= 0 && Double.isFinite(seconds)) max = Math.max(max, seconds);
                    } catch (NumberFormatException ignored) {
                        // Non-time entries can be native animation metadata such as easing.
                    }
                }
            }
        }
        return max;
    }

    private static String string(JsonObject object, String name) {
        JsonElement field = object.get(name);
        if (field == null || !field.isJsonPrimitive() || !field.getAsJsonPrimitive().isString()
                || field.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected a nonempty string: " + name);
        }
        return field.getAsString();
    }

    private static double time(String input) {
        double seconds = Double.parseDouble(input);
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid time " + input);
        return seconds;
    }
}
