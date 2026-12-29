package com.kltyton.interactiveanimation;

import com.kltyton.interactiveanimation.api.BoneMask;
import com.kltyton.interactiveanimation.api.CoordinateSemantics;
import com.kltyton.interactiveanimation.api.IkConstraint;
import com.kltyton.interactiveanimation.api.MotionWarp;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneBranch;
import com.kltyton.interactiveanimation.api.SceneCapabilities;
import com.kltyton.interactiveanimation.api.SceneComposition;
import com.kltyton.interactiveanimation.api.SceneDiagnostics;
import com.kltyton.interactiveanimation.api.SceneEvents;
import com.kltyton.interactiveanimation.api.SceneHandle;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneLayer;
import com.kltyton.interactiveanimation.api.SceneMatcher;
import com.kltyton.interactiveanimation.api.ScenePlanner;
import com.kltyton.interactiveanimation.api.ScenePriority;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.api.SceneSocket;
import com.kltyton.interactiveanimation.api.SceneStateMachine;
import com.kltyton.interactiveanimation.api.SceneSubject;
import com.kltyton.interactiveanimation.api.SceneTransaction;
import com.kltyton.interactiveanimation.api.TargetAnchor;
import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.ExternalPoseBridgeRegistry;
import com.kltyton.interactiveanimation.api.compat.TimeScaleRegistry;
import com.kltyton.interactiveanimation.api.compat.WorldFrameRegistry;
import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import com.kltyton.interactiveanimation.client.anchor.BoneTransformCache;
import com.kltyton.interactiveanimation.client.camera.CameraCollisionSolver;
import com.kltyton.interactiveanimation.client.camera.CameraRecoveryBlender;
import com.kltyton.interactiveanimation.client.compat.ExternalPoseCollaborator;
import com.kltyton.interactiveanimation.client.ik.ClientIkEvaluator;
import com.kltyton.interactiveanimation.client.network.ClientPredictionManager;
import com.kltyton.interactiveanimation.client.network.ClientTimelineCompensator;
import com.kltyton.interactiveanimation.client.network.PoseErrorSmoother;
import com.kltyton.interactiveanimation.client.network.PoseHistoryBuffer;
import com.kltyton.interactiveanimation.client.render.RenderPoseSnapshot;
import com.kltyton.interactiveanimation.client.render.RenderSnapshotStore;
import com.kltyton.interactiveanimation.mixin.SceneMixinPlugin;
import com.kltyton.interactiveanimation.scene.anchor.SemanticAnchorResolver;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.ScalarCurve;
import com.kltyton.interactiveanimation.scene.asset.SceneDefinition;
import com.kltyton.interactiveanimation.scene.asset.SceneReader;
import com.kltyton.interactiveanimation.scene.asset.SceneReloadMigrator;
import com.kltyton.interactiveanimation.scene.blend.BlendEvaluator;
import com.kltyton.interactiveanimation.scene.blend.PoseSnapshot;
import com.kltyton.interactiveanimation.scene.branch.BranchEvaluator;
import com.kltyton.interactiveanimation.scene.compat.ecosystem.BetterCombatAttackTracker;
import com.kltyton.interactiveanimation.scene.composition.CompositeSceneRuntime;
import com.kltyton.interactiveanimation.scene.entity.DisplayEntityDriver;
import com.kltyton.interactiveanimation.scene.entity.VanillaEntityRigAdapter;
import com.kltyton.interactiveanimation.scene.event.AuthoritativeEventLedger;
import com.kltyton.interactiveanimation.scene.frame.MovingFrameTracker;
import com.kltyton.interactiveanimation.scene.fsm.SceneStateMachineRuntime;
import com.kltyton.interactiveanimation.scene.ik.AimIkSolver;
import com.kltyton.interactiveanimation.scene.ik.FabrikSolver;
import com.kltyton.interactiveanimation.scene.ik.IkMath;
import com.kltyton.interactiveanimation.scene.ik.SolvedBoneOverride;
import com.kltyton.interactiveanimation.scene.ik.TwoBoneIkSolver;
import com.kltyton.interactiveanimation.scene.ik.VirtualBendLimbSolver;
import com.kltyton.interactiveanimation.scene.layer.BoneOwnershipArbiter;
import com.kltyton.interactiveanimation.scene.layer.PoseLayerCompositor;
import com.kltyton.interactiveanimation.scene.molang.MolangExpression;
import com.kltyton.interactiveanimation.scene.network.DeltaFrameCodec;
import com.kltyton.interactiveanimation.scene.network.NetworkLatencyTracker;
import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.ScenePacket;
import com.kltyton.interactiveanimation.scene.network.ServerPoseHistory;
import com.kltyton.interactiveanimation.scene.network.TickRateClock;
import com.kltyton.interactiveanimation.scene.planning.DynamicPathReplanner;
import com.kltyton.interactiveanimation.scene.planning.SceneReplanner;
import com.kltyton.interactiveanimation.scene.playback.RoleMotion;
import com.kltyton.interactiveanimation.scene.playback.SpatialPlacementSolver;
import com.kltyton.interactiveanimation.scene.prop.ScenePropManager;
import com.kltyton.interactiveanimation.scene.recovery.SafePositionResolver;
import com.kltyton.interactiveanimation.scene.recovery.SceneRecoveryGuard;
import com.kltyton.interactiveanimation.scene.terrain.FluidEnvironmentSensor;
import com.kltyton.interactiveanimation.scene.terrain.TerrainProfile;
import com.kltyton.interactiveanimation.scene.terrain.WorldMotionCorrector;
import com.kltyton.interactiveanimation.scene.warp.MotionWarpSolver;
import com.mojang.math.Transformation;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Deterministic pure-Java verification suite covering all 7 new AnimCue subsystems
 * (Motion Warping, Scene Recovery, Network Latency Compensation, Dynamic Target Anchors,
 * Inverse Kinematics, Scene Branching, Scene Blending) plus 0.1.3 backward compatibility.
 */
public final class AnimCueEngineSelfTest {
    private static int passed;

    public static void main(String[] args) {
        testJsonParsingAndBackwardCompat();
        testFixedFramePlayerPair();
        testDynamicTargetAnchors();
        testMotionWarping();
        testInverseKinematicsAndUniversalGrabTriad();
        testSceneExceptionRecovery();
        testNetworkLatencyCompensationAndPacketV2();
        testSceneBranchingAndBlending();
        testMultiSyncPointWarpingPriorityAndSpatialRelocate();
        testProtocolV3AndClientPredictionRollback();
        testDynamicSceneMatcherAndEnvironmentScoring();
        testSceneStateMachineLoopQteAndInterruptStack();
        testUniversalSocketsPropsAndEcosystemSpi();
        testAdaptiveCombatSuiteExampleParsing();
        testMolangEngineMathVariablesAndSpi();
        testMolangInCurvesConditionsEffectsAndSceneReader();
        testTransactionsLedgerEventsAndRewind();
        testDeltaSyncTickRateClockAndRenderSnapshots();
        testWorldMotionFluidReplannerAndMovingFrame();
        testBoneMasksLayerCompositorAndSceneComposition();
        testReloadMigrationDisplayVanillaRigCameraAndExternalPose();
        testCommonEcosystemContractsAndPerfBudget();
        testLocalTimeScaleAndDynamicPlaybackRate();
        testHighFpsSmoothInterpolationAndZero20HzStutter();
        System.out.println("ALL_TESTS_PASSED count=" + passed);
    }

    private static void testFixedFramePlayerPair() {
        String json = """
                {
                  "animations": {"pair": {"animation_length": 6.15, "timeline": {"3.0": "meet"}}},
                  "interactive_animation:interactions": {"pair": {"participants": [
                    {"role":"a", "type":"entity", "id":"minecraft:player",
                     "bones":{"interactive_animation:root":{"position":[0,0,0]}}},
                    {"role":"b", "type":"entity", "id":"minecraft:player",
                     "bones":{"interactive_animation:root":{"position":{"0":[0,0,24],"3":[0,0,8],"6.15":[0,0,24]},
                                                            "rotation":[0,180,0]}}}
                  ]}}
                }
                """;
        var id = new SceneId("test:pair.animation.json", "pair");
        var scene = SceneReader.read(id.file(), new StringReader(json)).get(id);
        assertNear(123, scene.length() * 20, 1e-6, "Pair scene duration at 20 TPS");
        assertTrue(scene.markers().equals(List.of(new SceneDefinition.Marker(3.0, "meet"))), "Pair marker");
        var anchor = new SceneSubject.Frame(new Vec3(10, 64, 2), 90);
        var motion = new RoleMotion(() -> anchor);
        var a = scene.participants().get(0).root();
        var b = scene.participants().get(1).root();
        assertTrue(a != null && !a.hasRotation() && b != null && b.hasRotation(), "Both players have roots");
        var clock = new TickRateClock(TickRateClock.Mode.TICK_RATE_AWARE, 0);
        for (int tick = 0; tick <= 123; tick++) {
            if (tick > 0) clock.advance(20, false, false, tick * 50_000_000L);
            double t = clock.elapsedSeconds();
            assertTrue((t >= scene.markers().get(0).seconds()) == (tick >= 60), "Marker on tick 60");
            assertTrue((t >= scene.length()) == (tick == 123), "Final pose on tick 123");
            var first = motion.sample(a, t);
            var second = motion.sample(b, t);
            assertNear(0, first.position().distanceTo(anchor.position()), 1e-6, "Stationary role");
            assertNear(90, first.rotation().y, 1e-6, "Omitted yaw follows frame");
            assertNear(270, second.rotation().y, 1e-6, "Opposing yaw relative to frame");
            double distance = 1.5 - (tick <= 60 ? tick / 60.0 : (123 - tick) / 63.0);
            assertNear(0, second.position().distanceTo(anchor.position().add(-distance, 0, 0)), 1e-5,
                    "Frame-relative approach and return at tick " + tick);
        }
        clock.reset(0.0, 0L);
        assertTrue(clock.advance(20, false, false, 50_000_000L) == clock.elapsedSeconds(), "Reset clears drift");
        pass("FixedFramePlayerPair");
    }

    private static void testJsonParsingAndBackwardCompat() {
        // 1. 0.1.3 legacy format without any new sections must parse identically.
        String legacyJson = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "animation.legacy.test": {
                      "animation_length": 1.0,
                      "bones": {}
                    }
                  },
                  "interactive_animation:interactions": {
                    "animation.legacy.test": {
                      "participants": [
                        {
                          "role": "actor",
                          "type": "entity",
                          "id": "minecraft:player",
                          "bones": {
                            "interactive_animation:root": {
                              "position": { "0.0": [0, 0, 0], "1.0": [0, 0, 16] }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
                """;
        var legacyMap = SceneReader.read("test:legacy.animation.json", new StringReader(legacyJson));
        SceneDefinition legacy = legacyMap.get(new SceneId("test:legacy.animation.json", "animation.legacy.test"));
        assertTrue(legacy != null, "Legacy 0.1.3 scene failed to parse");
        assertTrue(legacy.anchors().isEmpty(), "Legacy scene should have empty anchors");
        assertTrue(legacy.branches().isEmpty(), "Legacy scene should have empty branches");
        assertTrue(!legacy.blend().active(), "Legacy scene should have inactive blend");
        assertTrue(legacy.participants().get(0).motionWarping().isEmpty(), "Legacy participant should have empty warp");
        assertTrue(legacy.participants().get(0).ikConstraints().isEmpty(), "Legacy participant should have empty ik");

        // 2. Full 0.2.0 schema with all 5 new sections.
        String fullJson = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "animation.universal.grab": {
                      "animation_length": 1.2,
                      "bones": {},
                      "timeline": { "0.4": "check_counter" }
                    }
                  },
                  "interactive_animation:interactions": {
                    "animation.universal.grab": {
                      "blend": {
                        "in": { "seconds": 0.15, "curve": "smoothstep" },
                        "out": { "seconds": 0.20, "curve": "ease_out_quad", "mode": "post_release" }
                      },
                      "anchors": {
                        "victim_stand": { "role": "victim", "semantic": "front_chest", "clearance": true, "margin": 0.12, "ground_snap": true },
                        "victim_right_grip": { "role": "victim", "bone": "right_arm", "offset": [0, -2, 2], "fallback": "right_shoulder" },
                        "victim_head": { "role": "victim", "bone": "head", "fallback": "eye" }
                      },
                      "participants": [
                        {
                          "role": "attacker",
                          "type": "entity",
                          "id": "minecraft:player",
                          "motion_warping": [
                            { "id": "approach", "start": 0.0, "end": 0.35, "target": "victim_stand", "mode": "hybrid_approach", "axes": "xz", "warp_yaw": true }
                          ],
                          "ik": [
                            { "id": "look", "type": "aim", "chain": ["torso", "head"], "weights": [0.35, 0.65], "target": "victim_head", "weight": { "0.0": 0.0, "0.2": 1.0, "1.0": 0.0 } },
                            { "id": "right_hand", "type": "two_bone", "chain": ["right_arm"], "target": "victim_right_grip", "pole_hint": [-0.4, -0.3, -1.0], "weight": { "0.15": 0.0, "0.35": 1.0, "0.9": 1.0, "1.1": 0.0 } }
                          ],
                          "bones": {
                            "interactive_animation:root": { "position": { "0.0": [0, 0, 0], "0.35": [0, 0, 24] } }
                          }
                        },
                        {
                          "role": "victim",
                          "type": "entity",
                          "id": "minecraft:zombie"
                        }
                      ],
                      "branches": [
                        { "id": "low_prio", "trigger": "marker", "marker": "check_counter", "condition": "a", "target": "animation.alt_a", "blend_seconds": 0.15, "priority": 1 },
                        { "id": "high_prio", "trigger": "marker", "marker": "check_counter", "condition": "b", "target": "animation.alt_b", "blend_seconds": 0.2, "priority": 10 }
                      ]
                    }
                  }
                }
                """;
        SceneDefinition full = SceneReader.read("test:grab.animation.json", new StringReader(fullJson))
                .get(new SceneId("test:grab.animation.json", "animation.universal.grab"));
        assertTrue(full != null, "Full 0.2.0 scene failed to parse");
        assertNear(0.15, full.blend().in().seconds(), 1e-6, "blend in seconds");
        assertTrue(full.blend().outMode() == SceneBlend.OutMode.POST_RELEASE, "blend out mode");
        assertTrue(full.anchors().size() == 3, "anchor count");
        assertTrue(full.participants().get(0).motionWarping().size() == 1, "warp count");
        assertTrue(full.participants().get(0).ikConstraints().size() == 2, "ik count");
        assertTrue(full.branches().get(0).id().equals("high_prio"), "branches must sort descending by priority");

        // 3. Counter-example: warp window exceeding animation_length must reject.
        String invalidWarp = """
                {
                  "format_version": "1.8.0",
                  "animations": { "a": { "animation_length": 0.5, "bones": {} } },
                  "interactive_animation:interactions": {
                    "a": {
                      "participants": [{
                        "role": "p", "id": "minecraft:player",
                        "motion_warping": [{ "id": "bad", "start": 0.0, "end": 0.8, "target": "t" }]
                      }]
                    }
                  }
                }
                """;
        assertThrows(() -> SceneReader.read("test:bad.json", new StringReader(invalidWarp)),
                "Warp window exceeding animation_length must throw");
        pass("JsonParsingAndBackwardCompat");
    }

    private static void testDynamicTargetAnchors() {
        var babyZombie = new TargetAnchor.TargetMetrics(0.30, 0.98, 0.88, 0.54, 0.04);
        var player = new TargetAnchor.TargetMetrics(0.60, 1.80, 1.62, 1.00, 0.07);
        var ironGolem = new TargetAnchor.TargetMetrics(1.40, 2.70, 2.40, 1.50, 0.16);
        var standSpec = TargetAnchor.Spec.standInFront("stand", "victim", 0.12, true);
        var shoulderSpec = TargetAnchor.Spec.semantic("r_shoulder", "victim", TargetAnchor.SemanticPoint.RIGHT_SHOULDER);

        Vec3 targetBase = new Vec3(10.0, 64.0, 20.0);
        // Target facing South (yaw = 0, forward = +Z).
        var standBaby = SemanticAnchorResolver.resolveGeometric(targetBase, 0.0F, babyZombie, null, standSpec, 0.60);
        var standPlayer = SemanticAnchorResolver.resolveGeometric(targetBase, 0.0F, player, null, standSpec, 0.60);
        var standGolem = SemanticAnchorResolver.resolveGeometric(targetBase, 0.0F, ironGolem, null, standSpec, 0.60);

        double distBaby = standBaby.position().distanceTo(targetBase);
        double distPlayer = standPlayer.position().distanceTo(targetBase);
        double distGolem = standGolem.position().distanceTo(targetBase);
        assertTrue(distBaby < distPlayer && distPlayer < distGolem,
                "Clearance stand distance must scale with target body width: baby=" + distBaby
                        + " player=" + distPlayer + " golem=" + distGolem);
        assertNear(64.0, standGolem.position().y, 1e-6, "ground_snap should pin Y to target ground");
        assertNear(180.0, Math.abs(standGolem.yaw()), 1e-3, "stand yaw should face back toward target");

        var shBaby = SemanticAnchorResolver.resolveGeometric(targetBase, 0.0F, babyZombie, null, shoulderSpec, 0.60);
        var shGolem = SemanticAnchorResolver.resolveGeometric(targetBase, 0.0F, ironGolem, null, shoulderSpec, 0.60);
        assertTrue(shBaby.position().y < 65.0 && shGolem.position().y > 65.8,
                "Shoulder height must reflect target stature");

        // Tier-1 BoneTransformCache subscription, custom bone names, modern capture, & expiration test.
        BoneTransformCache.clear();
        BoneTransformCache.record(99, "head", new Vec3(1, 2, 3), new Quaternionf(), Vec3.ZERO);
        assertTrue(BoneTransformCache.query(99, "head") == null, "Unsubscribed entity must not populate cache");
        BoneTransformCache.setDetailedSubscriptions(Map.of(99, Set.of("head", "jaw")));
        assertTrue(BoneTransformCache.subscribedBones(99).contains("jaw"), "Detailed subscription must expose custom bone names");
        var mockHead = new net.minecraft.client.model.geom.ModelPart(List.of(), Map.of());
        mockHead.x = 0.0F;
        mockHead.y = 0.0F;
        mockHead.z = 0.0F;
        com.kltyton.interactiveanimation.client.render.ModelBones.captureSubscribedBones(
                99, new Vec3(10.0, 64.0, 20.0), 0.0F, 1.0F,
                name -> "head".equals(name) ? mockHead : null);
        var capturedHead = BoneTransformCache.query(99, "head");
        assertTrue(capturedHead != null, "Modern ModelBones capture must populate live bone cache");
        assertNear(65.5, capturedHead.worldPosition().y, 1e-4, "Captured head Y should sit 1.5 blocks (24px) above feet");
        for (int i = 0; i < 6; i++) BoneTransformCache.beginFrame();
        assertTrue(BoneTransformCache.query(99, "head") == null, "Stale bone entry must expire");
        BoneTransformCache.clear();

        // GeckoLib 5 hierarchical child bone regression test (left_arm -> qa_tip rotated 120 deg).
        Vec3 origin = new Vec3(10.0, 64.0, 20.0);
        var armRest = new com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath.BoneNode(
                5.0F, 22.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
        var tipNode = new com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath.BoneNode(
                5.0F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
        var tipAtRest = com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath.evaluateBedrockChain(
                List.of(armRest, tipNode), origin, 0.0F, 1.0F);
        assertNear(64.625, tipAtRest.position().y, 1e-4, "qa_tip at rest should be 10/16 = 0.625 above origin (0.75 below arm pivot)");

        var armRotated120 = new com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath.BoneNode(
                5.0F, 22.0F, 0.0F, 0.0F, 0.0F, 0.0F, (float) Math.toRadians(120.0), 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
        var tipAt120 = com.kltyton.interactiveanimation.scene.anchor.BoneHierarchyMath.evaluateBedrockChain(
                List.of(armRotated120, tipNode), origin, 0.0F, 1.0F);
        // 22/16 + (-0.75 * cos(120°)) = 1.375 + 0.375 = 1.75 above origin!
        assertNear(65.75, tipAt120.position().y, 1e-4, "qa_tip must follow parent left_arm 120° rotation (+0.375 above pivot)");
        assertNear(20.0 + 0.75 * Math.sin(Math.toRadians(120.0)), tipAt120.position().z, 1e-4,
                "qa_tip Z must swing forward with parent arm rotation");
        pass("DynamicTargetAnchors");
    }

    private static void testMotionWarping() {
        // 1. HYBRID_APPROACH eliminates start teleport and hits moving target cleanly.
        MotionWarp.Window approach = MotionWarp.Window.hybridApproach(
                "approach", 0.0, 0.4, "target_stand", MotionWarp.AxisMask.XZ, true);
        Vec3 realStart = new Vec3(2.5, 64.0, -1.5);
        BoneTrack.Pose initPose = new BoneTrack.Pose(realStart, new Vec3(0.0, 25.0, 0.0), BoneTrack.UNIT_SCALE);
        // Authored animation walks from (0,64,0) -> (0,64,2.0) along +Z over [0, 0.4], then stays at (0,64,2.0) to 1.0.
        java.util.function.DoubleFunction<BoneTrack.Pose> authored = t -> {
            double p = Math.min(1.0, Math.max(0.0, t / 0.4));
            return new BoneTrack.Pose(new Vec3(0.0, 64.0, 2.0 * p), new Vec3(0.0, 0.0, 0.0), BoneTrack.UNIT_SCALE);
        };
        var solver = new MotionWarpSolver(List.of(approach), initPose, authored);
        AtomicReference<MotionWarp.Target> movingTarget = new AtomicReference<>(
                MotionWarp.Target.at(new Vec3(4.0, 64.0, 1.5), 160.0F));

        BoneTrack.Pose atStart = solver.solve(0.0, authored, id -> movingTarget.get());
        assertNear(realStart.x, atStart.position().x, 1e-4, "HYBRID_APPROACH must start at real X (zero teleport)");
        assertNear(realStart.z, atStart.position().z, 1e-4, "HYBRID_APPROACH must start at real Z (zero teleport)");

        // Target shifts mid-approach!
        movingTarget.set(MotionWarp.Target.at(new Vec3(4.3, 64.0, 2.1), 170.0F));
        BoneTrack.Pose mid = solver.solve(0.2, authored, id -> movingTarget.get());
        assertTrue(mid.position().distanceTo(realStart) > 0.5 && mid.position().distanceTo(movingTarget.get().position()) > 0.5,
                "Mid-approach pose should interpolate smoothly");

        BoneTrack.Pose atEnd = solver.solve(0.4, authored, id -> movingTarget.get());
        assertNear(4.3, atEnd.position().x, 1e-3, "HYBRID_APPROACH must hit moving target X");
        assertNear(2.1, atEnd.position().z, 1e-3, "HYBRID_APPROACH must hit moving target Z");
        assertNear(170.0, atEnd.rotation().y, 1e-2, "HYBRID_APPROACH must align target yaw");

        // After window ends, offset must remain carried over (no snap back!).
        BoneTrack.Pose after = solver.solve(0.7, authored, id -> movingTarget.get());
        assertNear(4.3, after.position().x, 1e-3, "Post-window pose must preserve warped X");
        assertNear(2.1, after.position().z, 1e-3, "Post-window pose must preserve warped Z");

        // 2. Arc-length weighted SKEW_ADDITIVE produces ZERO foot-sliding during static pause beat [0.0..0.2].
        MotionWarp.Window skew = MotionWarp.Window.skew("lunge", 0.0, 0.5, "t", MotionWarp.AxisMask.XYZ, false);
        java.util.function.DoubleFunction<BoneTrack.Pose> pauseThenStep = t -> {
            double z = t <= 0.2 ? 0.0 : ((t - 0.2) / 0.3) * 2.0;
            return new BoneTrack.Pose(new Vec3(0.0, 0.0, z), Vec3.ZERO, BoneTrack.UNIT_SCALE);
        };
        var skewSolver = new MotionWarpSolver(List.of(skew), BoneTrack.IDENTITY, pauseThenStep);
        MotionWarp.Target dest = MotionWarp.Target.at(new Vec3(1.5, 0.0, 3.0));
        BoneTrack.Pose duringPause = skewSolver.solve(0.15, pauseThenStep, id -> dest);
        assertNear(0.0, duringPause.position().x, 1e-4, "Arc-length skew must NOT slide laterally during static pause");
        BoneTrack.Pose endSkew = skewSolver.solve(0.5, pauseThenStep, id -> dest);
        assertNear(1.5, endSkew.position().x, 1e-3, "Skew must arrive at target X by window end");
        assertNear(3.0, endSkew.position().z, 1e-3, "Skew must arrive at target Z by window end");
        pass("MotionWarping");
    }

    private static void testInverseKinematicsAndUniversalGrabTriad() {
        // 1. IkMath round-trip verification for key limb directions.
        List<Vec3> dirs = List.of(
                new Vec3(0, -1, 0),
                new Vec3(0, 0, 1),
                new Vec3(0, 1, 0),
                new Vec3(0.7071, 0, 0.7071).normalize(),
                new Vec3(-0.6, -0.5, 0.62).normalize(),
                new Vec3(0.3, 0.6, 0.74).normalize()
        );
        for (Vec3 d : dirs) {
            Vec3 euler = IkMath.limbDirectionToEulerDeg(d, null);
            Vec3 roundTrip = IkMath.eulerDegToLimbDirectionYUp(euler);
            assertNear(1.0, d.dot(roundTrip), 1e-3, "IkMath direction round-trip failed for " + d + " -> " + roundTrip);
        }

        // 2. TwoBoneIkSolver exact reach + soft-IK clamp + pole direction.
        Vec3 root = new Vec3(0, 1.4, 0);
        Vec3 reachable = new Vec3(0, 1.4, 0.55);
        Vec3 poleDown = new Vec3(0, -1, 0);
        var tb = TwoBoneIkSolver.solve(root, 0.375, 0.375, reachable, poleDown, 0.92, 0.998, 0.0, 155.0);
        assertNear(0.0, tb.endPos().distanceTo(reachable), 1e-4, "Two-bone IK must hit reachable target");
        assertTrue(tb.midPos().y < root.y, "Elbow must bend toward downward pole hint");
        assertTrue(tb.elbowBendRad() > 0.3, "Mid-range reach must produce elbow flexion");

        // Over-extended target must be soft-clamped smoothly without exceeding limb length.
        Vec3 farTarget = new Vec3(0, 1.4, 5.0);
        var tbFar = TwoBoneIkSolver.solve(root, 0.375, 0.375, farTarget, poleDown, 0.92, 0.998, 0.0, 155.0);
        assertTrue(tbFar.effectiveDistance() <= 0.75 * 0.998 + 1e-5, "Soft-IK must clamp reach below max limb length");
        assertTrue(tbFar.fullyExtended(), "Far target must flag fullyExtended");

        // 3. FABRIK 4-joint chain convergence.
        var joints = List.of(new Vec3(0, 0, 0), new Vec3(0, 0, 0.5), new Vec3(0, 0, 1.0), new Vec3(0, 0, 1.5));
        Vec3 fTarget = new Vec3(0.6, 0.5, 0.9);
        var fab = FabrikSolver.solve(joints, fTarget, new Vec3(0, 1, 0), 12, 0.95, 0.998);
        assertTrue(fab.residualError() < 1e-2, "FABRIK should converge closely, err=" + fab.residualError());

        // 4. End-to-End Universal Grab Triad: SAME grab constraints adapt to Baby Zombie vs Iron Golem!
        var aimSpec = IkConstraint.Spec.aim("look", List.of("torso", "head"), List.of(0.35, 0.65),
                "victim_head", ScalarCurve.ONE, 75.0, 60.0);
        var armSpec = IkConstraint.Spec.twoBone("right_hand", List.of("right_arm"),
                "victim_right_grip", new Vec3(-0.3, -0.8, -0.5), ScalarCurve.ONE);
        var standSpec = TargetAnchor.Spec.standInFront("victim_stand", "victim", 0.12, true);
        var headSpec = TargetAnchor.Spec.semantic("victim_head", "victim", TargetAnchor.SemanticPoint.EYE);
        var gripSpec = TargetAnchor.Spec.semantic("victim_right_grip", "victim", TargetAnchor.SemanticPoint.RIGHT_SHOULDER);

        Vec3 victimPos = new Vec3(0.0, 64.0, 0.0);
        var babyMetrics = new TargetAnchor.TargetMetrics(0.30, 0.98, 0.88, 0.54, 0.04);
        var golemMetrics = new TargetAnchor.TargetMetrics(1.40, 2.70, 2.40, 1.50, 0.16);

        // Evaluate attacker pose after Motion Warping lands at each target's dynamic stand anchor:
        var standBaby = SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, babyMetrics, null, standSpec, 0.6);
        var standGolem = SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, golemMetrics, null, standSpec, 0.6);

        var attackerAtBaby = new BoneTrack.Pose(standBaby.position(), new Vec3(0, standBaby.yaw(), 0), BoneTrack.UNIT_SCALE);
        var attackerAtGolem = new BoneTrack.Pose(standGolem.position(), new Vec3(0, standGolem.yaw(), 0), BoneTrack.UNIT_SCALE);

        Map<String, SolvedBoneOverride> ikBaby = ClientIkEvaluator.evaluate(null, attackerAtBaby,
                List.of(aimSpec, armSpec),
                id -> id.equals("victim_head")
                        ? SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, babyMetrics, null, headSpec, 0.6)
                        : SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, babyMetrics, null, gripSpec, 0.6),
                0.5, true);
        Map<String, SolvedBoneOverride> ikGolem = ClientIkEvaluator.evaluate(null, attackerAtGolem,
                List.of(aimSpec, armSpec),
                id -> id.equals("victim_head")
                        ? SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, golemMetrics, null, headSpec, 0.6)
                        : SemanticAnchorResolver.resolveGeometric(victimPos, 0.0F, golemMetrics, null, gripSpec, 0.6),
                0.5, true);

        // Positive pitch looks DOWN at baby zombie; negative pitch looks UP at iron golem!
        assertTrue(ikBaby.get("head").rotationDeg().x > 5.0, "Attacker must look DOWN at baby zombie");
        assertTrue(ikGolem.get("head").rotationDeg().x < -5.0, "Attacker must look UP at iron golem");
        assertTrue(ikBaby.get("torso").rotationDeg().x > 2.0 && ikGolem.get("torso").rotationDeg().x < -2.0,
                "Torso aim weight must lean down for baby zombie and back/up for iron golem");
        // Arm must pitch lower for baby zombie and much higher for iron golem!
        assertTrue(ikBaby.get("right_arm").rotationDeg().x > ikGolem.get("right_arm").rotationDeg().x,
                "Arm elevation must adapt automatically between baby zombie and iron golem");
        assertTrue(ikBaby.get("right_arm").hasBend() && ikGolem.get("right_arm").hasBend(),
                "PAL/bendy virtual two-bone IK must emit elbow bend angles");

        // Pure vanilla fallback (hasBend=false) still produces valid non-NaN rotation + bounded shift.
        var vanillaSol = VirtualBendLimbSolver.solve(new Vec3(-0.3125, 1.375, 0), new Vec3(-0.25, 1.2, 0.8),
                new Vec3(0, -1, 0), 1.0, false, 0.92, 0.998, 0.0, 155.0);
        assertTrue(vanillaSol.vanillaShoulderShiftPx().length() <= 2.1, "Vanilla shoulder shift must stay bounded");
        pass("InverseKinematicsAndUniversalGrabTriad");
    }

    private static void testSceneExceptionRecovery() {
        assertTrue(SceneRecoveryGuard.classifyFlags(false, false, false, false, false, true, 0, 4.0) == SceneRecovery.Reason.DEATH, "DEATH");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, false, false, true, false, true, 0, 4.0) == SceneRecovery.Reason.DIMENSION_CHANGE, "DIM");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, false, false, false, true, true, 0, 4.0) == SceneRecovery.Reason.DISCONNECT, "DISCONNECT");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, true, true, false, false, true, 0, 4.0) == SceneRecovery.Reason.CHUNK_UNLOAD, "CHUNK_UNLOAD");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, false, false, false, false, false, 0, 4.0) == SceneRecovery.Reason.CHUNK_UNLOAD, "CHUNK_NOT_LOADED");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, false, false, false, false, true, 12.5, 4.0) == SceneRecovery.Reason.TELEPORT, "TELEPORT");
        assertTrue(SceneRecoveryGuard.classifyFlags(true, false, false, false, false, true, 1.2, 4.0) == null, "Normal movement must not trigger teleport");

        SceneRecovery.Policy policy = SceneRecovery.Policy.DEFAULT
                .withOptionalRole("bystander")
                .onReason(SceneRecovery.Reason.TELEPORT, SceneRecovery.Action.CANCEL_SCENE);
        assertTrue(policy.actionFor(SceneRecovery.Reason.DEATH, "bystander") == SceneRecovery.Action.DETACH_ROLE, "Optional role detaches");
        assertTrue(policy.actionFor(SceneRecovery.Reason.DEATH, "attacker") == SceneRecovery.Action.CANCEL_SCENE, "Critical role cancels");

        // SafePositionResolver tests.
        Vec3 stuck = new Vec3(0, 64, 0);
        Vec3 safeFallback = new Vec3(5, 64, 5);
        Vec3 resolved = SafePositionResolver.chooseBestCandidate(stuck, safeFallback, p -> p.y >= 64.5);
        assertNear(64.5, resolved.y, 1e-6, "Should nudge up to nearest collision-free spot");
        Vec3 resolvedFallback = SafePositionResolver.chooseBestCandidate(stuck, safeFallback, p -> p.distanceTo(safeFallback) < 0.1);
        assertNear(5.0, resolvedFallback.x, 1e-6, "Should fall back to lastSafePos when local neighborhood is blocked");
        pass("SceneExceptionRecovery");
    }

    private static void testNetworkLatencyCompensationAndPacketV2() {
        var tracker = new NetworkLatencyTracker();
        UUID pid = UUID.randomUUID();
        short est1 = tracker.update(pid, 160);
        assertTrue(est1 == 80, "Initial one-way estimate should be RTT/2 = 80ms, got " + est1);
        short clamped = tracker.update(UUID.randomUUID(), 2000);
        assertTrue(clamped == 250, "Extreme RTT must clamp to 250ms max one-way lead");

        var comp = new ClientTimelineCompensator(2.0, 1.0, 0.15);
        boolean snap0 = comp.onAuthoritativeFrame(0.50, false, (short) 80, 1.0F);
        assertTrue(!snap0, "First frame must initialize without snap");
        assertNear(0.58, comp.renderedSeconds(), 1e-6, "Rendered clock should lead server by 80ms one-way latency");

        // Simulate 2 dropped server packets (2 client ticks): clock must keep advancing smoothly!
        comp.advanceTick(0.05);
        comp.advanceTick(0.05);
        assertTrue(comp.renderedSeconds() > 0.65, "Clock must advance smoothly across brief packet jitter");

        // Large lag spike (> 250ms) must trigger hard snap so PoseErrorSmoother can absorb it.
        boolean snapped = comp.onAuthoritativeFrame(1.40, false, (short) 80, 1.0F);
        assertTrue(snapped, "Large drift > 250ms must trigger snap");
        assertNear(1.48, comp.renderedSeconds(), 1e-6, "Snapped clock must align to new target");

        // Stale timeout watchdog test.
        for (int i = 0; i < 40; i++) comp.advanceTick(0.05);
        assertTrue(comp.isStale(40), "Client watchdog must flag stale remote scene after 40 silent ticks");

        // PoseHistoryBuffer out-of-order rejection + interpolation + bounded extrapolation.
        var history = new PoseHistoryBuffer();
        assertTrue(history.offer(1, 0.0, false, List.of(new BoneTrack.Pose(new Vec3(0, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE)), 0L), "seq 1");
        assertTrue(history.offer(2, 0.1, false, List.of(new BoneTrack.Pose(new Vec3(0, 0, 1), Vec3.ZERO, BoneTrack.UNIT_SCALE)), 0L), "seq 2");
        assertTrue(!history.offer(1, 0.0, false, List.of(BoneTrack.IDENTITY), 0L), "Out-of-order seq 1 must be rejected");
        assertNear(0.5, history.sampleRole(0, 0.05, 0.15).position().z, 1e-6, "Midpoint interpolation");
        double extrapZ = history.sampleRole(0, 0.15, 0.15).position().z;
        assertTrue(extrapZ > 1.0 && extrapZ < 1.5, "Bounded damped extrapolation should advance smoothly without overshoot: " + extrapZ);

        // PoseErrorSmoother exponential decay.
        var smoother = new PoseErrorSmoother(0.08);
        smoother.recordDiscontinuity(0,
                new BoneTrack.Pose(new Vec3(1, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE),
                new BoneTrack.Pose(new Vec3(0, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE));
        double beforeDecay = smoother.apply(0, BoneTrack.IDENTITY).position().x;
        smoother.decay(0.08);
        double afterDecay = smoother.apply(0, BoneTrack.IDENTITY).position().x;
        assertNear(1.0, beforeDecay, 1e-6, "Initial residual");
        assertTrue(afterDecay > 0.3 && afterDecay < 0.45, "Residual should decay exponentially: " + afterDecay);

        // ScenePacket v2 binary wire round-trip (START, BRANCH, STOP).
        UUID sid = UUID.randomUUID();
        var start = new ScenePacket.Start(new SceneId("m:a.json", "anim.a"), 42, true,
                PlaybackOptions.CameraMode.AUTO, true, true, false,
                List.of(new ScenePacket.Role(7, null, null, true, Map.of("torso", "body"))),
                SceneBlend.Config.of(0.15, 0.2), 1.0, 45);
        var frame = new ScenePacket.Frame(0.35, false,
                List.of(new BoneTrack.Pose(new Vec3(1, 2, 3), new Vec3(4, 5, 6), BoneTrack.UNIT_SCALE)),
                12, 999L, (short) 65, 1.0F, 0L, 3, 1L << 1);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        new ScenePacket(sid, start, frame).write(buf);
        ScenePacket decodedStart = ScenePacket.read(buf);
        assertTrue(decodedStart.session().equals(sid) && decodedStart.start().clientStaleTimeoutTicks() == 45, "START packet round-trip");
        assertTrue(decodedStart.frame().oneWayLatencyMs() == 65 && decodedStart.frame().sequence() == 12
                && decodedStart.frame().epoch() == 3
                && decodedStart.frame().isVisualOnly(1) && !decodedStart.frame().isVisualOnly(0),
                "FRAME latency, seq, epoch & visualOnlyMask round-trip");

        // Backward-compatibility: legacy 9-arg / 8-arg / 3-arg Frame constructors default visualOnlyMask=0L (and epoch=0),
        // and legacy wire buffers without trailing visualOnlyMask / epoch bytes decode cleanly.
        var legacyFrame9 = new ScenePacket.Frame(0.2, false, List.of(BoneTrack.IDENTITY), 1, 10L, (short) 0, 1.0F, 0L, 2);
        var legacyFrame8 = new ScenePacket.Frame(0.2, false, List.of(BoneTrack.IDENTITY), 1, 10L, (short) 0, 1.0F, 0L);
        var legacyFrame3 = new ScenePacket.Frame(0.2, false, List.of(BoneTrack.IDENTITY));
        assertTrue(legacyFrame9.epoch() == 2 && legacyFrame9.visualOnlyMask() == 0L
                && legacyFrame8.epoch() == 0 && legacyFrame8.visualOnlyMask() == 0L
                && legacyFrame3.epoch() == 0 && legacyFrame3.visualOnlyMask() == 0L,
                "Legacy Frame constructors default epoch=0 / visualOnlyMask=0L");
        var legacyWire = new FriendlyByteBuf(Unpooled.buffer());
        new ScenePacket(sid, null, legacyFrame8).write(legacyWire);
        // Drop both trailing VarInt(0) epoch and VarLong(0) visualOnlyMask (pre-hotfix v3 peer)
        var preHotfixBuf = new FriendlyByteBuf(legacyWire.retainedSlice(0, legacyWire.writerIndex() - 2));
        ScenePacket decodedPreHotfix = ScenePacket.read(preHotfixBuf);
        assertTrue(decodedPreHotfix.frame().epoch() == 0 && decodedPreHotfix.frame().visualOnlyMask() == 0L
                && decodedPreHotfix.frame().sequence() == 1,
                "Pre-hotfix v3 wire packet without trailing epoch/visualOnlyMask decodes cleanly");
        // Drop only trailing VarLong(0) visualOnlyMask (hotfix1/2 v3 peer)
        var hotfix2Wire = new FriendlyByteBuf(Unpooled.buffer());
        new ScenePacket(sid, null, legacyFrame9).write(hotfix2Wire);
        var hotfix2Buf = new FriendlyByteBuf(hotfix2Wire.retainedSlice(0, hotfix2Wire.writerIndex() - 1));
        ScenePacket decodedHotfix2 = ScenePacket.read(hotfix2Buf);
        assertTrue(decodedHotfix2.frame().epoch() == 2 && decodedHotfix2.frame().visualOnlyMask() == 0L,
                "Hotfix1/2 v3 wire packet without trailing visualOnlyMask preserves epoch and defaults visualOnlyMask=0L");

        // HOLD_VISUAL_POSE recovery policy & release markers
        var holdPolicy = SceneRecovery.Policy.DEFAULT
                .holdVisualPoseOnDeath("victim", "GAA_RagdollOnDead", "GAA_ExecutionToLie")
                .withVisualReleaseMarkers("*", "finisher_ragdoll");
        assertTrue(holdPolicy.actionFor(SceneRecovery.Reason.DEATH, "victim") == SceneRecovery.Action.HOLD_VISUAL_POSE,
                "HOLD_VISUAL_POSE configured for DEATH on role");
        assertTrue(holdPolicy.actionFor(SceneRecovery.Reason.ENTITY_REMOVED, "victim") == SceneRecovery.Action.HOLD_VISUAL_POSE,
                "HOLD_VISUAL_POSE configured for ENTITY_REMOVED on role");
        assertTrue(holdPolicy.actionFor(SceneRecovery.Reason.DEATH, null) == SceneRecovery.Action.CANCEL_SCENE,
                "HOLD_VISUAL_POSE falls back to CANCEL_SCENE for null subject role");
        assertTrue(holdPolicy.shouldReleaseVisualPose("victim", "GAA_RagdollOnDead")
                && holdPolicy.shouldReleaseVisualPose("victim", "GAA_ExecutionToLie")
                && !holdPolicy.shouldReleaseVisualPose("victim", "finisher_hit_1")
                && !holdPolicy.shouldReleaseVisualPose("other", "GAA_RagdollOnDead")
                && holdPolicy.shouldReleaseVisualPose("other", "finisher_ragdoll"),
                "Visual release marker matching honors per-role and wildcard markers");

        var branchBuf = new FriendlyByteBuf(Unpooled.buffer());
        var branch = new ScenePacket.Branch(new SceneId("m:a.json", "anim.b"), 0.25, SceneBlend.Curve.CUBIC_IN_OUT,
                false, List.of(new ScenePacket.Role(7, null, null, true, Map.of())), SceneBlend.Config.NONE);
        ScenePacket.branch(sid, branch, frame).write(branchBuf);
        ScenePacket decodedBranch = ScenePacket.read(branchBuf);
        assertTrue(decodedBranch.branch() != null && decodedBranch.branch().scene().animation().equals("anim.b")
                && decodedBranch.frame().epoch() == 3, "BRANCH packet & epoch round-trip");

        var stopBuf = new FriendlyByteBuf(Unpooled.buffer());
        ScenePacket.stop(sid, new ScenePacket.Stop(true, 0.2, SceneBlend.Curve.EASE_OUT_QUAD)).write(stopBuf);
        ScenePacket decodedStop = ScenePacket.read(stopBuf);
        assertTrue(decodedStop.frame() == null && decodedStop.stop().allowBlendOut() && Math.abs(decodedStop.stop().blendOutSeconds() - 0.2) < 1e-6, "STOP blend-out round-trip");

        // Wrong protocol version must reject cleanly.
        var badVer = new FriendlyByteBuf(Unpooled.buffer());
        badVer.writeByte(99);
        assertThrows(() -> ScenePacket.read(badVer), "Mismatched protocol version must fail cleanly");
        pass("NetworkLatencyCompensationAndPacketV2");
    }

    private static void testSceneBranchingAndBlending() {
        var r1 = new SceneBranch.Rule("low", SceneBranch.Trigger.WINDOW, "", 0.2, 0.8, "cond_a", "anim.low", 0.1, 1, true, true);
        var r2 = new SceneBranch.Rule("high", SceneBranch.Trigger.WINDOW, "", 0.2, 0.8, "cond_b", "other:file.json#anim.high", 0.25, 10, true, true);
        var sorted = List.of(r2, r1);
        var ctx = new SceneBranch.Context(null, new SceneId("base:s.json", "anim.base"), 0.5, null);

        var match = BranchEvaluator.selectWindowBranch(sorted, 0.5, ctx, Map.of("cond_a", c -> true, "cond_b", c -> true));
        assertTrue(match != null && match.id().equals("high"), "Higher priority matching branch must win");
        SceneId resolvedCrossFile = match.resolveTarget(ctx.currentScene());
        assertTrue(resolvedCrossFile.file().equals("other:file.json") && resolvedCrossFile.animation().equals("anim.high"), "Cross-file branch SceneId resolution");

        var noMatchOutsideWindow = BranchEvaluator.selectWindowBranch(sorted, 0.95, ctx, Map.of("cond_a", c -> true, "cond_b", c -> true));
        assertTrue(noMatchOutsideWindow == null, "Branch outside window must not trigger");

        // BlendEvaluator tests: blend-in, tail-fade, post-release, crossfade, and shortest-arc wrap.
        var cfg = SceneBlend.Config.of(0.2, 0.2, SceneBlend.Curve.LINEAR, SceneBlend.OutMode.TAIL_FADE);
        var wIn = BlendEvaluator.evaluate(cfg, 0.1, 1.0, false, 0, 0, null, null, 0, 0, null);
        assertNear(0.5, wIn.bones(), 1e-4, "Linear blend-in midpoint");
        var wTail = BlendEvaluator.evaluate(cfg, 0.9, 1.0, false, 0, 0, null, null, 0, 0, null);
        assertNear(0.5, wTail.bones(), 1e-4, "Linear tail-fade midpoint");
        var wPost = BlendEvaluator.evaluate(cfg, 1.0, 1.0, true, 0.1, 0.2, SceneBlend.Curve.LINEAR, null, 0, 0, null);
        assertNear(0.5, wPost.bones(), 1e-4, "Post-release blend-out midpoint");
        var wCross = BlendEvaluator.evaluate(SceneBlend.Config.NONE, 0.1, 1.0, false, 0, 0, null,
                PoseSnapshot.EMPTY, 0.1, 0.2, SceneBlend.Curve.LINEAR);
        assertTrue(wCross.isCrossfading() && Math.abs(wCross.crossfadeProgress() - 0.5F) < 1e-4F, "Branch crossfade midpoint");

        // Shortest-arc angle wrap (350 deg -> 10 deg must interpolate through 0 deg, not 180 deg!).
        double midDeg = BlendEvaluator.lerpAngleDeg(350.0, 10.0, 0.5);
        assertNear(0.0, MotionWarpSolver.wrapDegrees(midDeg), 1e-4, "Shortest-arc degree interpolation across 360/0 seam");
        pass("SceneBranchingAndBlending");
    }

    private static void testMultiSyncPointWarpingPriorityAndSpatialRelocate() {
        // 1. Multi-sync-point Motion Warping + slope pitch alignment
        var sp1 = new MotionWarp.SyncPoint(0.5, "mid_step", Vec3.ZERO, true, true);
        var window = MotionWarp.Window.hybridApproach("multi", 0.0, 1.0, "final_seat", MotionWarp.AxisMask.XYZ, true)
                .withSyncPoints(List.of(sp1))
                .withSlopeAlignment(true);
        var solver = new MotionWarpSolver(
                List.of(window),
                new BoneTrack.Pose(new Vec3(0, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE),
                t -> new BoneTrack.Pose(new Vec3(0, 0, t * 2.0), Vec3.ZERO, BoneTrack.UNIT_SCALE));
        assertTrue(solver.segmentCount() == 2, "Window with 1 interior sync point must split into 2 segments");
        var targets = Map.of(
                "mid_step", MotionWarp.Target.at(new Vec3(0, 0.5, 1.5), 45.0F, 12.0F),
                "final_seat", MotionWarp.Target.at(new Vec3(1.0, 1.0, 3.0), 90.0F, 0.0F));
        BoneTrack.Pose pMid = solver.solve(0.5, t -> new BoneTrack.Pose(new Vec3(0, 0, t * 2.0), Vec3.ZERO, BoneTrack.UNIT_SCALE), targets::get);
        assertNear(1.5, pMid.position().z, 1e-2, "Mid sync point Z must align");
        assertNear(12.0, pMid.rotation().x, 1e-2, "Mid sync point slope pitch must align");
        BoneTrack.Pose pEnd = solver.solve(1.0, t -> new BoneTrack.Pose(new Vec3(0, 0, t * 2.0), Vec3.ZERO, BoneTrack.UNIT_SCALE), targets::get);
        assertNear(3.0, pEnd.position().z, 0.25, "End sync point Z must converge");

        // 2. ScenePriority preemption checks
        assertTrue(!ScenePriority.Config.DEFAULT.canPreempt(ScenePriority.BACKGROUND), "Default REJECT must not preempt");
        assertTrue(ScenePriority.Config.preemptLower(ScenePriority.FINISHER).canPreempt(ScenePriority.COMBAT), "FINISHER preempts COMBAT");
        assertTrue(!ScenePriority.Config.preemptLower(ScenePriority.COMBAT).canPreempt(ScenePriority.COMBAT), "PREEMPT_LOWER does not preempt equal");
        assertTrue(ScenePriority.Config.preemptEqualOrLower(ScenePriority.COMBAT).canPreempt(ScenePriority.COMBAT), "PREEMPT_EQUAL_OR_LOWER preempts equal");

        // 3. SpatialPlacementSolver auto-rotates scene away from wall at z > 0.5
        var fp = List.of(new SpatialPlacementSolver.ParticipantFootprint(null, new Vec3(0, 0, 1.0)));
        var rel = SpatialPlacementSolver.solve(Vec3.ZERO, 0.0F, fp, SpatialPlacementSolver.Options.DEFAULT,
                (e, pos) -> pos.z <= 0.5);
        assertTrue(rel.relocated() && rel.clear(), "SpatialPlacementSolver must rotate scene clear of wall");
        assertTrue(Math.abs(rel.yaw()) > 15.0F, "Scene must rotate away from blocked forward wall");
        pass("MultiSyncPointWarpingPriorityAndSpatialRelocate");
    }

    private static void testProtocolV3AndClientPredictionRollback() {
        UUID sid = UUID.randomUUID();
        UUID predId = UUID.randomUUID();
        var start = new ScenePacket.Start(new SceneId("m:a.json", "anim.a"), 10, true,
                PlaybackOptions.CameraMode.AUTO, true, false, false,
                List.of(new ScenePacket.Role(7, null, null, true, Map.of())),
                SceneBlend.Config.NONE, 1.0, 40, predId);
        var frame = new ScenePacket.Frame(0.1, false,
                List.of(BoneTrack.IDENTITY), 1, 100L, (short) 25, 1.0F, 0L);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        new ScenePacket(sid, start, frame).write(buf);
        ScenePacket decoded = ScenePacket.read(buf);
        assertTrue(predId.equals(decoded.start().predictionId()), "Protocol v3 START must preserve predictionId");

        // Reject prediction & role/prop mutation wire round-trip
        var rejBuf = new FriendlyByteBuf(Unpooled.buffer());
        ScenePacket.rejectPrediction(predId).write(rejBuf);
        assertTrue(predId.equals(ScenePacket.read(rejBuf).rejectedPredictionId()), "REJECT_PREDICTION round-trip");

        var roleBuf = new FriendlyByteBuf(Unpooled.buffer());
        ScenePacket.mutateRole(sid, new ScenePacket.RoleMutation("victim",
                new ScenePacket.Role(99, null, null, true, Map.of("head", "head")))).write(roleBuf);
        ScenePacket decodedRole = ScenePacket.read(roleBuf);
        assertTrue(decodedRole.roleMutation() != null && decodedRole.roleMutation().replacement().entityId() == 99, "MUTATE_ROLE round-trip");

        // C2S SceneClientPacket round-trip
        var c2sBuf = new FriendlyByteBuf(Unpooled.buffer());
        SceneClientPacket.input(sid, "struggle", SceneClientPacket.InputAction.MASH, 42).write(c2sBuf);
        SceneClientPacket c2s = SceneClientPacket.read(c2sBuf);
        assertTrue(c2s.type() == SceneClientPacket.Type.INPUT_EVENT && "struggle".equals(c2s.inputKey()) && c2s.clientTick() == 42, "C2S input round-trip");

        // ClientPredictionManager confirm & timeout rollback
        var pm = new ClientPredictionManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        pm.register(p1, p1, 4, 0.15);
        pm.register(p2, p2, 2, 0.15);
        assertTrue(pm.confirm(p1) != null && !pm.isPending(p1), "Prediction confirm must consume entry");
        assertTrue(pm.tickAndCollectExpired().isEmpty(), "Tick 1 must not expire timeout=2");
        var expired = pm.tickAndCollectExpired();
        assertTrue(expired.size() == 1 && expired.get(0).predictionId().equals(p2), "Tick 2 must expire p2 for rollback");
        pass("ProtocolV3AndClientPredictionRollback");
    }

    private static void testDynamicSceneMatcherAndEnvironmentScoring() {
        var backStab = SceneMatcher.Candidate.of(
                new SceneId("m:c.json", "anim.backstab"),
                SceneMatcher.Criteria.ANY.withSector(SceneMatcher.RelativeSector.BACK)
                        .withDistance(0.3, 2.5)
                        .requireEnvironment(SceneMatcher.EnvironmentTag.WALL_BEHIND_TARGET),
                10, 1.0);
        var frontGrab = SceneMatcher.Candidate.of(
                new SceneId("m:c.json", "anim.front_grab"),
                SceneMatcher.Criteria.ANY.withSector(SceneMatcher.RelativeSector.FRONT).withDistance(0.3, 2.5),
                5, 1.0);
        var fallbackAny = SceneMatcher.Candidate.of(new SceneId("m:c.json", "anim.any"), SceneMatcher.Criteria.ANY, 0, 1.0);

        // Actor stands behind target (target faces +Z yaw=0, actor at z=-1.2 -> BACK), target has wall behind at 0.8 blocks.
        var targetTerrainWall = new TerrainProfile(64, true, new Vec3(0, 1, 0), 0, 10, 0.8, 0, 10, false, false, false);
        var ctxBackWall = new SceneMatcher.Context(null, null, "minecraft:zombie",
                new Vec3(0, 64, -1.2), 0.0F, new Vec3(0, 64, 0), 0.0F,
                TargetAnchor.TargetMetrics.UNIT, TargetAnchor.TargetMetrics.UNIT,
                TerrainProfile.FLAT_OPEN, targetTerrainWall);
        var selected = SceneMatcher.select(ctxBackWall, List.of(frontGrab, fallbackAny, backStab));
        assertTrue(selected.isPresent() && selected.get().sceneId().animation().equals("anim.backstab"),
                "Dynamic matcher must select backstab when behind target against a wall");
        assertTrue(selected.get().environment().contains(SceneMatcher.EnvironmentTag.WALL_BEHIND_TARGET), "Environment tag detected");
        pass("DynamicSceneMatcherAndEnvironmentScoring");
    }

    private static void testSceneStateMachineLoopQteAndInterruptStack() {
        var sGrab = new SceneStateMachine.StateNode("grab", new SceneId("m:f.json", "grab"),
                SceneStateMachine.PlaybackMode.ONCE, 0, 0, List.of(),
                List.of(new SceneStateMachine.Transition(SceneStateMachine.TransitionTrigger.ON_END, "", 0, 0, "",
                        "struggle", 0.1, SceneBlend.Curve.SMOOTHSTEP, false, false)));
        var qte = new SceneStateMachine.QteWindow("q1", "struggle", SceneStateMachine.QteMode.MASH_COUNT,
                0.1, 0.9, 3.0, "escaped", "finisher", 0.15, SceneBlend.Curve.SMOOTHSTEP);
        var sStruggle = new SceneStateMachine.StateNode("struggle", new SceneId("m:f.json", "struggle"),
                SceneStateMachine.PlaybackMode.LOOPING, 3, 5.0, List.of(qte), List.of());
        var sHit = new SceneStateMachine.StateNode("interrupt_hit", new SceneId("m:f.json", "hit"),
                SceneStateMachine.PlaybackMode.ONCE, 0, 0, List.of(), List.of());
        var sEscaped = new SceneStateMachine.StateNode("escaped", new SceneId("m:f.json", "escaped"),
                SceneStateMachine.PlaybackMode.ONCE, 0, 0, List.of(), List.of());
        var sFinisher = new SceneStateMachine.StateNode("finisher", new SceneId("m:f.json", "finisher"),
                SceneStateMachine.PlaybackMode.ONCE, 0, 0, List.of(), List.of());
        var def = new SceneStateMachine.Definition("grab", Map.of(
                "grab", sGrab, "struggle", sStruggle, "interrupt_hit", sHit, "escaped", sEscaped, "finisher", sFinisher));

        var rt = new SceneStateMachineRuntime(def);
        var d1 = rt.onClipEnd(1.0, null, Map.of());
        assertTrue(d1.action() == SceneStateMachineRuntime.ActionType.TRANSITION && "struggle".equals(rt.currentState().name()),
                "grab -> struggle transition");

        // Push interrupt sub-state, finish it, verify automatic pop back to struggle!
        var dPush = rt.pushInterruptState("interrupt_hit", 0.1, SceneBlend.Curve.LINEAR);
        assertTrue(dPush.action() == SceneStateMachineRuntime.ActionType.TRANSITION && rt.stackDepth() == 1, "Push interrupt state");
        var dPop = rt.onClipEnd(0.4, null, Map.of());
        assertTrue(dPop.action() == SceneStateMachineRuntime.ActionType.TRANSITION && "struggle".equals(rt.currentState().name()) && rt.stackDepth() == 0,
                "Interrupt sub-state must auto-pop back to struggle");

        // Mash 3 times inside QTE window -> escaped!
        assertTrue(rt.onClientInput("struggle", SceneClientPacket.InputAction.MASH, 0.3).action() == SceneStateMachineRuntime.ActionType.CONTINUE, "Mash 1");
        assertTrue(rt.onClientInput("struggle", SceneClientPacket.InputAction.MASH, 0.4).action() == SceneStateMachineRuntime.ActionType.CONTINUE, "Mash 2");
        var dQte = rt.onClientInput("struggle", SceneClientPacket.InputAction.MASH, 0.5);
        assertTrue(dQte.action() == SceneStateMachineRuntime.ActionType.TRANSITION && dQte.qteSucceeded()
                && "escaped".equals(rt.currentState().name()), "Mash 3 must succeed QTE and switch to escaped");
        pass("SceneStateMachineLoopQteAndInterruptStack");
    }

    private static void testUniversalSocketsPropsAndEcosystemSpi() {
        // 1. 6DoF Socket composition & slerp interpolation
        var base = new SceneSocket.Transform(new Vec3(10, 64, 10), new Quaternionf().rotationY((float) Math.toRadians(90)), new Vec3(1, 0, 0));
        var composed = base.composeLocal(new Vec3(0, 0, 1), Vec3.ZERO);
        assertNear(11.0, composed.position().x, 1e-4, "Socket local +Z rotated 90 deg Y must point +X");

        // 2. ScenePropManager spawn, smooth transfer, and release
        var pm = new ScenePropManager();
        var spec = new SceneProp.Spec("key", null, null, "attacker", "right_hand", Vec3.ZERO, Vec3.ZERO, new Vec3(1, 1, 1));
        pm.spawn(spec);
        var sockA = new SceneSocket.Transform(new Vec3(0, 0, 0), new Quaternionf(), new Vec3(0, 0, 1));
        var sockB = new SceneSocket.Transform(new Vec3(2, 0, 0), new Quaternionf(), new Vec3(0, 0, 1));
        pm.transfer(new SceneProp.Transfer("key", "victim", "left_hand", 0.4), 1.0,
                (role, s) -> "attacker".equals(role) ? sockA : sockB);
        SceneSocket.Transform mid = pm.get("key").evaluateWorldTransform(1.2,
                (role, s) -> "attacker".equals(role) ? sockA : sockB);
        assertNear(1.0, mid.position().x, 1e-4, "Prop transfer midpoint must smoothly interpolate");
        assertTrue(pm.release("key") != null && pm.isEmpty(), "Prop release removes active prop");

        // 3. WorldFrameRegistry coordinate round-trip (e.g. Valkyrien Skies / Create moving ship frame)
        var shipFrame = new WorldFrameRegistry.ReferenceFrame("test_ship", new Vec3(100, 70, -50),
                new Quaternionf().rotationY((float) Math.toRadians(90)), new Vec3(0.2, 0, 0), "test");
        Vec3 worldPt = shipFrame.toWorld(new Vec3(0, 2, 3));
        Vec3 localBack = shipFrame.toLocal(worldPt);
        assertNear(0.0, localBack.x, 1e-4, "WorldFrame local X round-trip");
        assertNear(2.0, localBack.y, 1e-4, "WorldFrame local Y round-trip");
        assertNear(3.0, localBack.z, 1e-4, "WorldFrame local Z round-trip");

        // 3b. 3D basis-to-quaternion extraction (matches Create X-axis 60 deg bearing rotation & SBW 3D pitch/roll)
        double rad60 = Math.toRadians(60.0);
        Vec3 ex60 = new Vec3(1.0, 0.0, 0.0);
        Vec3 ey60 = new Vec3(0.0, Math.cos(rad60), Math.sin(rad60));
        Vec3 ez60 = new Vec3(0.0, -Math.sin(rad60), Math.cos(rad60));
        Quaternionf q60 = WorldFrameRegistry.ReferenceFrame.quaternionFromBasis(ex60, ey60, ez60, 0.0F);
        var bearingFrame = new WorldFrameRegistry.ReferenceFrame("create_bearing", new Vec3(10, 64, 5), q60, Vec3.ZERO, "create");
        Vec3 mappedZ = bearingFrame.toWorld(new Vec3(0, 0, 1)).subtract(bearingFrame.origin());
        assertNear(ez60.x, mappedZ.x, 1e-4, "60 deg X-axis bearing basis Z.x");
        assertNear(ez60.y, mappedZ.y, 1e-4, "60 deg X-axis bearing basis Z.y");
        assertNear(ez60.z, mappedZ.z, 1e-4, "60 deg X-axis bearing basis Z.z");
        Vec3 roundTrip = bearingFrame.toLocal(bearingFrame.toWorld(new Vec3(1.5, -0.75, 2.25)));
        assertNear(1.5, roundTrip.x, 1e-4, "3D bearing round-trip X");
        assertNear(-0.75, roundTrip.y, 1e-4, "3D bearing round-trip Y");
        assertNear(2.25, roundTrip.z, 1e-4, "3D bearing round-trip Z");
        Quaternionf qFallback = WorldFrameRegistry.ReferenceFrame.quaternionFromBasis(Vec3.ZERO, ey60, ez60, 90.0F);
        var fallbackFrame = new WorldFrameRegistry.ReferenceFrame("fallback", Vec3.ZERO, qFallback, Vec3.ZERO, "test");
        assertNear(90.0, fallbackFrame.frameYawDegrees(), 1e-2, "Degenerate basis falls back to yaw");

        // 4. CombatBridgeRegistry query, BetterCombat server tracker & cancelUpswing ASM patch verification
        assertTrue(CombatBridgeRegistry.queryState(null).equals(CombatBridgeRegistry.CombatState.NONE), "Null entity combat state");
        UUID bcPlayer = UUID.randomUUID();
        assertTrue(!BetterCombatAttackTracker.isWindowActive(bcPlayer, null, 88L), "Tracker idle before strike");
        BetterCombatAttackTracker.recordWindow(bcPlayer, null, 89L, 6L);
        assertTrue(BetterCombatAttackTracker.isWindowActive(bcPlayer, null, 89L), "Tracker active on strike tick");
        assertTrue(BetterCombatAttackTracker.isWindowActive(bcPlayer, null, 95L), "Tracker active through follow-through");
        assertTrue(!BetterCombatAttackTracker.isWindowActive(bcPlayer, null, 96L), "Tracker expires after swing");
        BetterCombatAttackTracker.recordWindow(bcPlayer, null, 100L, 6L);
        BetterCombatAttackTracker.clear(bcPlayer);
        assertTrue(!BetterCombatAttackTracker.isWindowActive(bcPlayer, null, 101L), "Tracker clear resets immediately");
        verifyBetterCombatCancelAsmPatch();
        pass("UniversalSocketsPropsAndEcosystemSpi");
    }

    public interface SyntheticBcClient {
        int getUpswingTicks();
        float getSwingProgress();
        void cancelUpswing();
    }

    private static void verifyBetterCombatCancelAsmPatch() {
        try {
            String internalName = "com/kltyton/interactiveanimation/SyntheticBcClientImpl";
            String ifaceName = SyntheticBcClient.class.getName().replace('.', '/');
            var cn = new org.objectweb.asm.tree.ClassNode();
            cn.version = org.objectweb.asm.Opcodes.V17;
            cn.access = org.objectweb.asm.Opcodes.ACC_PUBLIC;
            cn.name = internalName;
            cn.superName = "java/lang/Object";
            cn.interfaces = List.of(ifaceName);

            cn.visitField(org.objectweb.asm.Opcodes.ACC_PRIVATE, "upswingTicks", "I", null, null);
            cn.visitField(org.objectweb.asm.Opcodes.ACC_PRIVATE, "lastSwingDuration", "F", null, null);

            // Constructor: sets upswingTicks = 3, lastSwingDuration = 10.0F
            var ctor = cn.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
            ctor.visitCode();
            ctor.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            ctor.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            ctor.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            ctor.visitInsn(org.objectweb.asm.Opcodes.ICONST_3);
            ctor.visitFieldInsn(org.objectweb.asm.Opcodes.PUTFIELD, internalName, "upswingTicks", "I");
            ctor.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            ctor.visitLdcInsn(10.0F);
            ctor.visitFieldInsn(org.objectweb.asm.Opcodes.PUTFIELD, internalName, "lastSwingDuration", "F");
            ctor.visitInsn(org.objectweb.asm.Opcodes.RETURN);
            ctor.visitMaxs(2, 1);
            ctor.visitEnd();

            // getUpswingTicks(): return this.upswingTicks;
            var getUp = cn.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "getUpswingTicks", "()I", null, null);
            getUp.visitCode();
            getUp.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            getUp.visitFieldInsn(org.objectweb.asm.Opcodes.GETFIELD, internalName, "upswingTicks", "I");
            getUp.visitInsn(org.objectweb.asm.Opcodes.IRETURN);
            getUp.visitMaxs(1, 1);
            getUp.visitEnd();

            // getSwingProgress(): return this.lastSwingDuration <= 0.0F ? 1.0F : 0.2F;
            var getProg = cn.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "getSwingProgress", "()F", null, null);
            var activeLabel = new org.objectweb.asm.Label();
            getProg.visitCode();
            getProg.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            getProg.visitFieldInsn(org.objectweb.asm.Opcodes.GETFIELD, internalName, "lastSwingDuration", "F");
            getProg.visitInsn(org.objectweb.asm.Opcodes.FCONST_0);
            getProg.visitInsn(org.objectweb.asm.Opcodes.FCMPG);
            getProg.visitJumpInsn(org.objectweb.asm.Opcodes.IFGT, activeLabel);
            getProg.visitInsn(org.objectweb.asm.Opcodes.FCONST_1);
            getProg.visitInsn(org.objectweb.asm.Opcodes.FRETURN);
            getProg.visitLabel(activeLabel);
            getProg.visitLdcInsn(0.2F);
            getProg.visitInsn(org.objectweb.asm.Opcodes.FRETURN);
            getProg.visitMaxs(2, 1);
            getProg.visitEnd();

            // cancelUpswing(): mirrors Better Combat 1.9.0 (if upswingTicks > 0 -> no-op, leaves upswingTicks = 3!)
            var cancel = cn.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "cancelUpswing", "()V", null, null);
            var retLabel = new org.objectweb.asm.Label();
            cancel.visitCode();
            cancel.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            cancel.visitFieldInsn(org.objectweb.asm.Opcodes.GETFIELD, internalName, "upswingTicks", "I");
            cancel.visitJumpInsn(org.objectweb.asm.Opcodes.IFLE, retLabel);
            cancel.visitLabel(retLabel);
            cancel.visitInsn(org.objectweb.asm.Opcodes.RETURN);
            cancel.visitMaxs(1, 1);
            cancel.visitEnd();

            assertTrue(SceneMixinPlugin.patchBetterCombatCancel(cn), "patchBetterCombatCancel must patch synthetic class");

            var cw = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_FRAMES);
            cn.accept(cw);
            byte[] bytes = cw.toByteArray();
            var loader = new ClassLoader(AnimCueEngineSelfTest.class.getClassLoader()) {
                Class<?> define() {
                    return defineClass("com.kltyton.interactiveanimation.SyntheticBcClientImpl", bytes, 0, bytes.length);
                }
            };
            Class<?> defined = loader.define();
            assertTrue(defined != null, "Patched class must pass JVM verifier");
            SyntheticBcClient client = (SyntheticBcClient) defined.getDeclaredConstructor().newInstance();
            assertTrue(client.getUpswingTicks() == 3, "Initial upswingTicks == 3");
            assertTrue(client.getSwingProgress() < 1.0F, "Initial swing in progress");
            client.cancelUpswing();
            assertTrue(client.getUpswingTicks() == 0, "Patched cancelUpswing must zero upswingTicks");
            assertNear(1.0, client.getSwingProgress(), 1e-4, "Patched cancelUpswing must clear swing progress");
        } catch (Exception e) {
            throw new AssertionError("BetterCombat cancel ASM patch test failed: " + e.getMessage(), e);
        }
    }

    private static void testAdaptiveCombatSuiteExampleParsing() {
        try {
            Path example = null;
            Path dir = Path.of("").toAbsolutePath().normalize();
            for (int depth = 0; depth < 8 && dir != null; depth++) {
                Path candidate = dir.resolve("examples/adaptive-combat-suite/adaptive_combat_suite.animation.json");
                if (Files.isRegularFile(candidate)) {
                    example = candidate;
                    break;
                }
                dir = dir.getParent();
            }
            assertTrue(example != null, "adaptive_combat_suite.animation.json must exist in ancestor directory");
            String json = Files.readString(example);
            var defs = SceneReader.read("example:adaptive_combat_suite.animation.json", new StringReader(json));
            var main = defs.get(new SceneId("example:adaptive_combat_suite.animation.json", "animation.combat.takedown_grab"));
            assertTrue(main != null, "Main takedown scene parsed");
            assertTrue(main.matchCriteria() != null && main.matchCriteria().sector() == SceneMatcher.RelativeSector.BACK, "Match criteria parsed");
            assertTrue(main.sockets().containsKey("victim_collar_left"), "Sockets parsed");
            assertTrue(main.props().size() == 1 && "combat_dagger".equals(main.props().get(0).id()), "Props parsed");
            assertTrue(main.stateMachine() != null && main.stateMachine().states().size() == 3, "StateMachine parsed");
            assertTrue("victim_collar_left".equals(main.anchors().get("victim_collar_grip").socket()), "Anchor socket ref parsed");
            var warp = main.participants().get(0).motionWarping().get(0);
            assertTrue(warp.collisionPolicy() == MotionWarp.CollisionPolicy.DETOUR && warp.alignToSlope() && warp.syncPoints().size() == 1,
                    "Multi-sync-point DETOUR slope-aligned warp parsed");
            pass("AdaptiveCombatSuiteExampleParsing");
        } catch (Exception e) {
            throw new AssertionError("Failed reading adaptive_combat_suite example: " + e.getMessage(), e);
        }
    }

    private static void testMolangEngineMathVariablesAndSpi() {
        MolangVariableStore vars = new MolangVariableStore();
        MolangContext ctx = new MolangContext(null, null, "attacker", 0.5, 2.0, 0.25F, vars, Map.of("hit_scale", 1.5));

        // 1. Degree-based Bedrock trigonometry & PAL MochaMathExtensions easings
        assertNear(1.0, MolangExpression.parse("math.sin(90)").evaluate(ctx), 1e-6, "math.sin(90 deg) == 1");
        assertNear(-1.0, MolangExpression.parse("math.cos(180)").evaluate(ctx), 1e-6, "math.cos(180 deg) == -1");
        assertNear(90.0, MolangExpression.parse("math.atan2(1, 0)").evaluate(ctx), 1e-6, "math.atan2(1,0) == 90 deg");
        assertNear(0.75, MolangExpression.parse("math.ease_out_quad(0.5)").evaluate(ctx), 1e-6, "PAL ease_out_quad(0.5)");
        assertNear(0.125, MolangExpression.parse("math.ease_in_cubic(0.5)").evaluate(ctx), 1e-6, "PAL ease_in_cubic(0.5)");
        assertNear(0.5, MolangExpression.parse("math.hermite_blend(0.5)").evaluate(ctx), 1e-6, "hermite_blend(0.5)");
        assertNear(0.5, MolangExpression.parse("q.anim_time").evaluate(ctx), 1e-6, "q.anim_time");
        assertNear(2.0, MolangExpression.parse("q.anim_length").evaluate(ctx), 1e-6, "q.anim_length");
        assertNear(1.5, MolangExpression.parse("c.hit_scale").evaluate(ctx), 1e-6, "c.hit_scale");

        // 2. Multi-statement scripts, t.* temps, v.* persistent vars, ??, ?:, logical ops, return
        double scriptResult = MolangExpression.parse(
                "t.a = 3; v.combo = (v.combo ?? 0) + t.a; t.flag = v.combo >= 3 && q.anim_time > 0.2; return t.flag ? v.combo * 2 : -1;")
                .evaluate(ctx);
        assertNear(6.0, scriptResult, 1e-6, "Multi-statement return script");
        assertNear(3.0, vars.get("combo"), 1e-6, "v.combo persisted in store");
        assertNear(7.0, MolangExpression.parse("(v.missing ?? 7)").evaluate(ctx), 1e-6, "Null-coalescing fallback");

        // 3. Public SPI: custom query, parameterized query function, custom math, and fallback ecosystem bridge
        MolangRegistry.registerQuery("selftest_power", c -> 42.0);
        MolangRegistry.registerQueryFunction("selftest_scale", (a, c) -> a.length > 0 ? a[0] * 10.0 : 0.0);
        MolangRegistry.registerMathFunction("selftest_double", (a, c) -> a.length > 0 ? a[0] * 2.0 : 0.0);
        AtomicReference<Double> syncedExternal = new AtomicReference<>(9.0);
        MolangRegistry.registerBridge(new MolangRegistry.MolangBridge() {
            @Override public String modId() { return "selftest_ecosystem"; }
            @Override public int priority() { return 40; }
            @Override public double resolveQuery(String name, double[] a, MolangContext c) {
                if ("anim_time".equals(name)) return 999.0; // MUST NOT shadow AnimCue built-in q.anim_time!
                if ("custom_mod_charge".equals(name)) return 7.5;
                return Double.NaN;
            }
            @Override public double readVariable(String name, MolangContext c) {
                return "ext_charge".equals(name) ? syncedExternal.get() : Double.NaN;
            }
            @Override public void writeVariable(String name, double value, MolangContext c) {
                if ("ext_charge".equals(name)) syncedExternal.set(value);
            }
        });
        assertNear(42.0, MolangExpression.parse("q.selftest_power").evaluate(ctx), 1e-6, "SPI registerQuery");
        assertNear(35.0, MolangExpression.parse("q.selftest_scale(3.5)").evaluate(ctx), 1e-6, "SPI registerQueryFunction");
        assertNear(16.0, MolangExpression.parse("math.selftest_double(8)").evaluate(ctx), 1e-6, "SPI registerMathFunction");
        assertNear(0.5, MolangExpression.parse("q.anim_time").evaluate(ctx), 1e-6,
                "Fallback bridge MUST NOT shadow AnimCue authoritative q.anim_time");
        assertNear(7.5, MolangExpression.parse("q.custom_mod_charge").evaluate(ctx), 1e-6,
                "Fallback bridge custom query resolves cleanly");
        assertNear(9.0, MolangExpression.parse("v.ext_charge").evaluate(ctx), 1e-6,
                "External bridge variable read");
        MolangExpression.parse("v.ext_charge = 15;").evaluate(ctx);
        assertNear(15.0, syncedExternal.get(), 1e-6, "External bridge variable write propagation");
        assertTrue(MolangExpression.looksLikeTimelineScript("v.combo = v.combo + 1;"), "Script detected");
        assertTrue(!MolangExpression.looksLikeTimelineScript("hit_window"), "Plain marker label is NOT a script");
        pass("MolangEngineMathVariablesAndSpi");
    }

    private static void testMolangInCurvesConditionsEffectsAndSceneReader() {
        String molangSceneJson = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "animation.test.molang": {
                      "animation_length": 2.0,
                      "loop": false,
                      "bones": {},
                      "timeline": {
                        "0.0": "v.charge = 1; v.bend_y = 20;",
                        "0.5": "v.charge = v.charge + 1;"
                      },
                      "sound_effects": {
                        "0.25": {
                          "effect": "minecraft:entity.player.attack.sweep",
                          "volume": "0.5 + v.charge * 0.25",
                          "pitch": "1.0 + math.sin(q.anim_time * 180) * 0.2",
                          "condition": "v.charge >= 1",
                          "pre_effect_script": "v.sfx_fired = 1;"
                        }
                      },
                      "particle_effects": {
                        "0.5": {
                          "effect": "minecraft:crit",
                          "locator": "right_hand",
                          "count": "math.floor(3 + v.charge * 2)",
                          "speed": "0.1 * v.charge",
                          "offset": ["v.charge * 0.5", "0.25", 0],
                          "condition": "v.charge >= 2",
                          "pre_effect_script": "v.vfx_fired = 1;"
                        }
                      }
                    }
                  },
                  "interactive_animation:interactions": {
                    "animation.test.molang": {
                      "participants": [
                        {
                          "role": "attacker",
                          "type": "entity",
                          "id": "minecraft:player",
                          "bones": {
                            "interactive_animation:root": {
                              "position": { "0.0": ["q.anim_time * 16", 0, 0], "1.0": ["q.anim_time * 16", 0, 0] }
                            },
                            "right_arm": {
                              "rotation": { "0.0": ["math.sin(q.anim_time * 180) * 90", 0, 0] },
                              "bend": { "0.0": ["math.cos(q.anim_time * 180) * 30", "v.bend_y", 0] }
                            },
                            "left_arm": {
                              "rotation": { "0.0": [10, 20, 30] }
                            }
                          },
                          "ik": [
                            {
                              "id": "molang_ik",
                              "type": "two_bone",
                              "chain": ["right_arm"],
                              "target": "hand_anchor",
                              "weight": "math.clamp(v.charge * 0.5, 0, 1)"
                            }
                          ]
                        }
                      ],
                      "camera": {
                        "position": { "0.0": [0, "v.charge * 4", 0] }
                      },
                      "anchors": {
                        "hand_anchor": { "role": "attacker", "bone": "right_arm" }
                      },
                      "branches": [
                        {
                          "id": "charged_branch",
                          "trigger": "window",
                          "start": 0.2,
                          "end": 1.5,
                          "condition": "v.charge >= 2 && q.anim_time >= 0.4",
                          "target": "animation.test.followup"
                        }
                      ],
                      "state_machine": {
                        "initial_state": "charge",
                        "states": {
                          "charge": {
                            "scene": "animation.test.molang",
                            "playback_mode": "once",
                            "transitions": [
                              { "trigger": "on_condition", "condition": "v.charge >= 2", "target_state": "release" }
                            ]
                          },
                          "release": { "scene": "animation.test.molang", "playback_mode": "once" }
                        }
                      }
                    }
                  }
                }
                """;
        var defs = SceneReader.read("test:molang.animation.json", new StringReader(molangSceneJson));
        SceneDefinition def = defs.get(new SceneId("test:molang.animation.json", "animation.test.molang"));
        assertTrue(def != null, "MoLang scene parsed");

        MolangVariableStore vars = new MolangVariableStore();
        MolangContext ctxAt05 = new MolangContext(null, null, "attacker", 0.5, 2.0, 0.0F, vars, Map.of());

        // Execute timeline scripts at t=0.0 and t=0.5
        MolangExpression.parse(def.markers().get(0).instruction()).evaluate(ctxAt05);
        assertNear(1.0, vars.get("charge"), 1e-6, "Timeline t=0 set v.charge=1");
        assertNear(20.0, vars.get("bend_y"), 1e-6, "Timeline t=0 set v.bend_y=20");

        // Dynamic vs constant curve fast-path check
        var attacker = def.participants().get(0);
        assertTrue(attacker.root().position().isDynamic(), "Root MoLang curve is dynamic");
        assertTrue(attacker.bones().get("right_arm").isDynamic(), "right_arm MoLang curve is dynamic");
        assertTrue(!attacker.bones().get("left_arm").isDynamic(), "Pure numeric left_arm hits constant fast path");
        assertNear(8.0, attacker.root().position().sample(0.5, ctxAt05).x, 1e-5, "Root position MoLang at t=0.5 -> 8px");
        assertNear(90.0, attacker.bones().get("right_arm").sample(0.5, ctxAt05).rotation().x, 1e-5,
                "right_arm rotation sin(90)*90 == 90");
        assertNear(20.0, attacker.bones().get("right_arm").bend().sample(0.5, ctxAt05).y, 1e-5,
                "PAL More Rotation bend Y axis reads v.bend_y == 20");
        assertNear(4.0, def.camera().position().sample(0.5, ctxAt05).y, 1e-5, "Camera position reads v.charge*4 == 4");
        assertNear(0.5, attacker.ikConstraints().get(0).weight().sampleClamped01(0.5, ctxAt05), 1e-5,
                "IK weight MoLang evaluates to 0.5 when v.charge=1");

        // BranchEvaluator with MoLang condition: false at v.charge=1, true after timeline t=0.5 increments v.charge=2
        var branchCtx1 = new SceneBranch.Context(null, def.id(), 0.5, null, ctxAt05);
        assertTrue(BranchEvaluator.selectWindowBranch(def.branches(), 0.5, branchCtx1, Map.of()) == null,
                "MoLang branch must NOT fire while v.charge==1");
        MolangExpression.parse(def.markers().get(1).instruction()).evaluate(ctxAt05);
        assertNear(2.0, vars.get("charge"), 1e-6, "Timeline t=0.5 incremented v.charge=2");
        assertNear(1.0, attacker.ikConstraints().get(0).weight().sampleClamped01(0.5, ctxAt05), 1e-5,
                "IK weight MoLang updates to 1.0 when v.charge=2");
        var branchMatch = BranchEvaluator.selectWindowBranch(def.branches(), 0.5, branchCtx1, Map.of());
        assertTrue(branchMatch != null && "charged_branch".equals(branchMatch.id()),
                "MoLang branch fires once v.charge>=2");

        // StateMachine on_condition with MoLang
        var fsm = new SceneStateMachineRuntime(def.stateMachine());
        var tr = fsm.tick(0.05, 0.5, branchCtx1, Map.of());
        assertTrue(tr.action() == SceneStateMachineRuntime.ActionType.TRANSITION
                && tr.targetState() != null && "release".equals(tr.targetState().name()),
                "FSM on_condition MoLang transition triggers release state");

        // Sound & Particle MoLang parameters parsed and evaluated
        var sfx = def.sounds().get(0);
        assertTrue(sfx.condition() != null && sfx.condition().evaluateBool(ctxAt05), "Sound condition v.charge>=1 passes");
        assertNear(1.0, sfx.volume().evaluate(ctxAt05), 1e-5, "Sound volume 0.5 + 2*0.25 == 1.0");
        assertNear(1.2, sfx.pitch().evaluate(ctxAt05), 1e-5, "Sound pitch 1.0 + sin(90)*0.2 == 1.2");
        var vfx = def.particles().get(0);
        assertTrue(vfx.condition() != null && vfx.condition().evaluateBool(ctxAt05), "Particle condition v.charge>=2 passes");
        assertTrue((int) Math.round(vfx.count().evaluate(ctxAt05)) == 7, "Particle count floor(3 + 2*2) == 7");
        assertNear(0.2, vfx.speed().evaluate(ctxAt05), 1e-5, "Particle speed 0.1*2 == 0.2");
        assertNear(1.0, vfx.offset().sample(0.5, ctxAt05).x, 1e-5, "Particle offset.x == 1.0");
        pass("MolangInCurvesConditionsEffectsAndSceneReader");
    }

    private static void testTransactionsLedgerEventsAndRewind() {
        // A01: Transaction receipt invariants
        UUID txId = UUID.randomUUID();
        SceneId sid = new SceneId("test:tx.animation.json", "animation.tx.demo");
        SceneTransaction.Receipt rolled = SceneTransaction.Receipt.rolledBack(
                txId, sid, SceneTransaction.AbortReason.PRIORITY_REJECTED, "conflict", 100L);
        assertTrue(!rolled.committed() && rolled.phase() == SceneTransaction.Phase.ROLLED_BACK
                && rolled.abortReason() == SceneTransaction.AbortReason.PRIORITY_REJECTED, "Rollback receipt valid");

        // A01/A02: SceneEvents bus isolation & ordering
        List<SceneEvents.Type> seen = new ArrayList<>();
        try (var sub1 = SceneEvents.subscribe(e -> { throw new RuntimeException("boom"); });
             var sub2 = SceneEvents.subscribe(e -> seen.add(e.type()))) {
            SceneEvents.emit(new SceneEvents.Event(SceneEvents.Type.TX_BEGIN, null, sid, 100L, 0.0, "begin", null));
            SceneEvents.emit(new SceneEvents.Event(SceneEvents.Type.MARKER_FIRED, null, sid, 105L, 0.25, "hit", null));
        }
        assertTrue(seen.equals(List.of(SceneEvents.Type.TX_BEGIN, SceneEvents.Type.MARKER_FIRED)),
                "SceneEvents isolates throwing listener and preserves order");

        // A02: AuthoritativeEventLedger strict idempotency + epoch reset
        AuthoritativeEventLedger ledger = new AuthoritativeEventLedger(UUID.randomUUID());
        assertTrue(ledger.tryClaim(AuthoritativeEventLedger.CueKind.MARKER, 0, 0.25), "First marker claim succeeds");
        assertTrue(!ledger.tryClaim(AuthoritativeEventLedger.CueKind.MARKER, 0, 0.25), "Duplicate marker claim blocked");
        assertTrue(ledger.tryClaim(AuthoritativeEventLedger.CueKind.SOUND, 0, 0.25), "Different CueKind at same time allowed");
        ledger.advanceEpoch();
        assertTrue(ledger.tryClaim(AuthoritativeEventLedger.CueKind.MARKER, 0, 0.25), "New epoch permits re-claim");

        // A04: ServerPoseHistory finite-horizon rewind & interpolation
        ServerPoseHistory history = new ServerPoseHistory(20, 0.5);
        history.record(100, 0.0, Map.of("actor", new BoneTrack.Pose(new Vec3(0, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE)));
        history.record(110, 0.5, Map.of("actor", new BoneTrack.Pose(new Vec3(5, 0, 0), new Vec3(0, 90, 0), BoneTrack.UNIT_SCALE)));
        history.record(120, 1.0, Map.of("actor", new BoneTrack.Pose(new Vec3(10, 0, 0), new Vec3(0, 180, 0), BoneTrack.UNIT_SCALE)));
        BoneTrack.Pose rewound025 = history.sampleRoleRewound("actor", 0.25).orElseThrow();
        assertNear(7.5, rewound025.position().x, 1e-4, "Rewind 0.25s interpolates x=7.5");
        BoneTrack.Pose clampedRewind = history.sampleRoleRewound("actor", 3.0).orElseThrow();
        assertNear(5.0, clampedRewind.position().x, 1e-4, "Excessive rewind clamped to maxRewindSeconds=0.5");
        pass("TransactionsLedgerEventsAndRewind");
    }

    private static void testDeltaSyncTickRateClockAndRenderSnapshots() {
        // A03: DeltaFrameCodec quantization, suppression, and heartbeat
        DeltaFrameCodec codec = new DeltaFrameCodec(1.0e-5, 0.04, 1.0e-4, 3);
        UUID viewer = UUID.randomUUID();
        List<BoneTrack.Pose> base = DeltaFrameCodec.quantize(List.of(
                new BoneTrack.Pose(new Vec3(1.0001, 2.0, 3.0), new Vec3(0, 45.0, 0), BoneTrack.UNIT_SCALE)));
        ScenePacket.Frame f1 = new ScenePacket.Frame(0.05, false, base, 1, 100L, (short) 20, 1.0F, 0L);
        ScenePacket.Frame f2 = new ScenePacket.Frame(0.10, false, base, 2, 101L, (short) 20, 1.0F, 0L);
        ScenePacket.Frame f3 = new ScenePacket.Frame(0.15, false, base, 3, 102L, (short) 20, 1.0F, 0L);
        ScenePacket.Frame f4 = new ScenePacket.Frame(0.20, false, base, 4, 103L, (short) 20, 1.0F, 0L);
        ScenePacket.Frame f5 = new ScenePacket.Frame(0.25, false, base, 5, 104L, (short) 20, 1.0F, 0L);
        assertTrue(codec.shouldTransmit(viewer, f1, false), "First frame always transmitted");
        assertTrue(!codec.shouldTransmit(viewer, f2, false), "Identical pose frame 2 suppressed");
        assertTrue(!codec.shouldTransmit(viewer, f3, false), "Identical pose frame 3 suppressed");
        assertTrue(!codec.shouldTransmit(viewer, f4, false), "Identical pose frame 4 suppressed");
        assertTrue(codec.shouldTransmit(viewer, f5, false), "Heartbeat transmits after maxSkipTicks");
        ScenePacket.Frame frozenFrame = new ScenePacket.Frame(0.25, false, base, 6, 105L, (short) 20, 0.0F, 0L);
        assertTrue(codec.shouldTransmit(viewer, frozenFrame, false), "PlaybackRate change (freeze) transmits immediately");
        ScenePacket.Frame nextEpochFrame = new ScenePacket.Frame(0.25, false, base, 7, 106L, (short) 20, 0.0F, 0L, 1);
        assertTrue(codec.shouldTransmit(viewer, nextEpochFrame, false), "Authoritative epoch advance transmits immediately");
        ScenePacket.Frame visualOnlyFrame = new ScenePacket.Frame(0.25, false, base, 8, 107L, (short) 20, 0.0F, 0L, 1, 1L);
        assertTrue(codec.shouldTransmit(viewer, visualOnlyFrame, false), "HOLD_VISUAL_POSE visualOnlyMask change transmits immediately");

        // A03/A05: ClientTimelineCompensator sequence guard & freeze support
        ClientTimelineCompensator comp = new ClientTimelineCompensator(5.0, 1.0);
        comp.onAuthoritativeFrame(10, 1.0, false, (short) 0, 1.0F);
        assertTrue(comp.lastAcceptedSequence() == 10, "Accepted sequence 10");
        comp.onAuthoritativeFrame(8, 0.2, false, (short) 0, 1.0F);
        assertTrue(comp.lastAcceptedSequence() == 10, "Out-of-order sequence 8 rejected");
        comp.onAuthoritativeFrame(11, 1.05, false, (short) 0, 0.0F);
        assertNear(1.05, comp.renderedSeconds(), 1e-5, "Frozen rate=0.0 immediately updates renderedSeconds on arrival");
        comp.advanceTick(0.05);
        assertNear(1.05, comp.renderedSeconds(), 1e-5, "Frozen rate=0.0 holds timeline steady");
        comp.onAuthoritativeFrame(12, 1.10, false, (short) 0, 0.0F);
        assertNear(1.10, comp.renderedSeconds(), 1e-5, "/tick step 1 immediately advances frozen client timeline by +0.05s");

        // A05: TickRateClock freeze / step / rate scale / low-TPS bounded catchup
        TickRateClock clock = new TickRateClock(TickRateClock.Mode.TICK_RATE_AWARE, 0.0);
        assertNear(0.0, clock.advance(20.0F, true, false, 1_000_000_000L), 1e-6, "Frozen world pauses clock");
        assertNear(0.0, clock.effectivePlaybackRate(), 1e-6, "Frozen effective rate is 0.0");
        assertNear(0.05, clock.advance(20.0F, true, true, 1_050_000_000L), 1e-6, "/tick step advances 0.05s");
        clock.advance(40.0F, false, false, 1_075_000_000L);
        assertNear(2.0, clock.effectivePlaybackRate(), 1e-5, "/tick rate 40 sets effective rate 2.0");

        TickRateClock lagClock = new TickRateClock(TickRateClock.Mode.LOW_TPS_COMPENSATED, 0.0);
        lagClock.advance(20.0F, false, false, 0L);
        double caughtUp = lagClock.advance(20.0F, false, false, 1_000_000_000L); // 1 second stall
        assertNear(TickRateClock.MAX_LOW_TPS_STEP_SECONDS, caughtUp, 1e-6, "Low-TPS catchup bounded to MAX_LOW_TPS_STEP_SECONDS");

        // A08/A09: RenderSnapshotStore lock-free atomic publish & concurrent reads
        RenderSnapshotStore.clear();
        RenderPoseSnapshot snap = new RenderPoseSnapshot(
                77, UUID.randomUUID(), "attacker", true, BoneTrack.IDENTITY,
                1.0F, 1.0F, Map.of("right_arm", BoneTrack.IDENTITY), Map.of("right_arm", new Vec3(0, 15, 0)),
                Map.of(), 1L);
        long rev = RenderSnapshotStore.publish(Map.of(77, snap));
        assertTrue(rev >= 1L && RenderSnapshotStore.get(77) != null, "Snapshot published and readable");
        assertNear(15.0, RenderSnapshotStore.get(77).bendDeg("right_arm").y, 1e-5, "Bend channel preserved in snapshot");
        RenderSnapshotStore.clear();
        pass("DeltaSyncTickRateClockAndRenderSnapshots");
    }

    private static void testWorldMotionFluidReplannerAndMovingFrame() {
        // A10/A11/A14: WorldMotionCorrector pure checks (step-up, ceiling clamp, lava hazard, water buoyancy, cliff)
        Vec3 from = new Vec3(0, 64.0, 0);
        Vec3 desired = new Vec3(1, 64.0, 0);
        var stepRes = WorldMotionCorrector.correctPure(from, desired, 1.8, 64.5, 3.0,
                FluidEnvironmentSensor.FluidSample.DRY, WorldMotionCorrector.Policy.DEFAULT);
        assertNear(64.5, stepRes.adjustedPosition().y, 1e-5, "VoxelShape slab steps up to 64.5");
        assertTrue(stepRes.adjustments().contains(WorldMotionCorrector.Adjustment.VOXEL_STEP_UP), "VOXEL_STEP_UP flagged");
        // Consecutive step (0.0 -> 0.5 -> 1.0): preserve accumulated terrainLiftY across slab -> stair/platform
        double terrainLiftY = stepRes.adjustedPosition().y - desired.y;
        Vec3 nextDesired = new Vec3(2.0, 64.0 + terrainLiftY, 0.0);
        var stepRes2 = WorldMotionCorrector.correctPure(stepRes.adjustedPosition(), nextDesired, 1.8, 65.0, 3.0,
                FluidEnvironmentSensor.FluidSample.DRY, WorldMotionCorrector.Policy.STRICT_SAFE);
        assertNear(65.0, stepRes2.adjustedPosition().y, 1e-5, "Consecutive step climbs from 64.5 to 65.0");

        var ceilRes = WorldMotionCorrector.correctPure(from, desired, 1.8, 64.0, 1.2,
                FluidEnvironmentSensor.FluidSample.DRY, WorldMotionCorrector.Policy.DEFAULT);
        assertNear(0.0, ceilRes.adjustedPosition().x, 1e-5, "Low ceiling clamps movement back to start");
        assertTrue(ceilRes.adjustments().contains(WorldMotionCorrector.Adjustment.CEILING_CLAMPED), "CEILING_CLAMPED flagged");

        var lavaSample = new FluidEnvironmentSensor.FluidSample(FluidEnvironmentSensor.FluidKind.LAVA, 1.0, 65.0, false, true);
        var lavaRes = WorldMotionCorrector.correctPure(from, desired, 1.8, 64.0, 3.0, lavaSample, WorldMotionCorrector.Policy.DEFAULT);
        assertNear(0.0, lavaRes.adjustedPosition().x, 1e-5, "Lava hazard avoided");
        assertTrue(lavaRes.adjustments().contains(WorldMotionCorrector.Adjustment.HAZARD_AVOIDED), "HAZARD_AVOIDED flagged");

        var waterSample = new FluidEnvironmentSensor.FluidSample(FluidEnvironmentSensor.FluidKind.WATER, 1.5, 65.5, false, false);
        var waterRes = WorldMotionCorrector.correctPure(from, desired, 1.8, 64.0, 3.0, waterSample, WorldMotionCorrector.Policy.DEFAULT);
        assertTrue(waterRes.adjustments().contains(WorldMotionCorrector.Adjustment.FLUID_BUOYANCY), "Water buoyancy applied");
        assertTrue(waterRes.adjustedPosition().y > 64.0, "Water buoyancy lifts entity toward surface");

        var cliffRes = WorldMotionCorrector.correctPure(from, desired, 1.8, Double.NaN, 3.0,
                FluidEnvironmentSensor.FluidSample.DRY, WorldMotionCorrector.Policy.STRICT_SAFE);
        assertTrue(cliffRes.adjustments().contains(WorldMotionCorrector.Adjustment.CLIFF_CLAMPED), "Cliff drop clamped");

        // A12: DynamicPathReplanner & SceneReplanner
        var detour = DynamicPathReplanner.solvePure(Vec3.ZERO, new Vec3(0, 0, 2), p -> Math.abs(p.x) > 0.4);
        assertTrue(detour.replanned() && !detour.blocked() && Math.abs(detour.lateralAngleDeg()) > 0.0,
                "DynamicPathReplanner detours laterally around obstacle");

        SceneId curId = new SceneId("test:replan.animation.json", "animation.base");
        SceneId altId = new SceneId("test:replan.animation.json", "animation.wall_slam");
        var candCur = SceneMatcher.Candidate.of(curId, SceneMatcher.Criteria.ANY);
        var candAlt = SceneMatcher.Candidate.of(altId, SceneMatcher.Criteria.ANY);
        ScenePlanner.Plan plan = new ScenePlanner.Plan(
                List.of(candCur, candAlt),
                0.2, 10.0, 0.15, 2, true, true);
        SceneReplanner replanner = new SceneReplanner(plan);
        var dec = replanner.decideFromRanking(curId, List.of(
                new SceneMatcher.Result(candCur, 50.0, 0.0F, Set.of()),
                new SceneMatcher.Result(candAlt, 45.0, 0.0F, Set.of())), true, false);
        assertTrue(dec.shouldSwitch() && altId.equals(dec.targetScene())
                && dec.reason() == ScenePlanner.ReplanReason.PATH_BLOCKED, "Replanner switches on PATH_BLOCKED");

        // A13: MovingFrameTracker 6DoF angular velocity & graceful carrier-lost transfer
        MovingFrameTracker tracker = new MovingFrameTracker();
        var fA = new WorldFrameRegistry.ReferenceFrame("ship_1", new Vec3(10, 64, 0), new Quaternionf(), Vec3.ZERO, "vs2");
        var fB = new WorldFrameRegistry.ReferenceFrame("ship_1", new Vec3(11, 64, 0),
                new Quaternionf().rotationY((float) Math.toRadians(9.0)), Vec3.ZERO, "vs2");
        tracker.update(fA, 0.05);
        var derived = tracker.update(fB, 0.05);
        assertNear(20.0, derived.linearVelocity().x, 1e-3, "Derived linear velocity = 1 block / 0.05s = 20 m/s");
        assertTrue(derived.angularVelocityRadPerSec().length() > 1.0, "Derived non-zero angular velocity from ship yaw");
        tracker.update(null, 0.05);
        assertTrue(tracker.carrierLost() && tracker.isTransferring(), "Lost carrier triggers smooth transfer to world frame");
        pass("WorldMotionFluidReplannerAndMovingFrame");
    }

    private static void testBoneMasksLayerCompositorAndSceneComposition() {
        // A15: BoneMask disjointness & BoneOwnershipArbiter
        assertTrue(!BoneMask.UPPER_BODY.overlaps(BoneMask.LOWER_BODY), "UPPER_BODY and LOWER_BODY are disjoint");
        assertTrue(BoneMask.UPPER_BODY.overlaps(BoneMask.ARMS), "UPPER_BODY overlaps ARMS");
        assertTrue(!BoneMask.ROOT_ONLY.overlaps(BoneMask.NO_ROOT), "ROOT_ONLY and NO_ROOT are disjoint");

        BoneOwnershipArbiter arbiter = new BoneOwnershipArbiter();
        UUID ent = UUID.randomUUID();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID s3 = UUID.randomUUID();
        arbiter.acquire(ent, new BoneOwnershipArbiter.Claim(s1, 0,
                new SceneLayer.Config(0, SceneLayer.BlendMode.OVERRIDE, BoneMask.LOWER_BODY, 1.0F, false)));
        var upperEval = arbiter.evaluate(ent, new BoneOwnershipArbiter.Claim(s2, 0,
                new SceneLayer.Config(1, SceneLayer.BlendMode.MASKED_BLEND, BoneMask.UPPER_BODY, 0.8F, false)));
        assertTrue(upperEval.compatible(), "Disjoint upper-body layer coexists with lower-body layer");
        var addEval = arbiter.evaluate(ent, new BoneOwnershipArbiter.Claim(s3, 0,
                SceneLayer.Config.additiveOverlay(2, BoneMask.FULL, 0.5F)));
        assertTrue(addEval.compatible(), "Additive overlay always coexists");
        var fullConflict = arbiter.evaluate(ent, new BoneOwnershipArbiter.Claim(s3, 0, SceneLayer.Config.BASE));
        assertTrue(!fullConflict.compatible(), "Full-body OVERRIDE conflicts with existing LOWER_BODY root claim");

        // A16: PoseLayerCompositor (base OVERRIDE + upper MASKED_BLEND + additive recoil)
        var baseLayer = new PoseLayerCompositor.LayerSample(
                SceneLayer.Config.BASE,
                new BoneTrack.Pose(new Vec3(1, 0, 0), Vec3.ZERO, BoneTrack.UNIT_SCALE),
                1.0F, 1.0F,
                Map.of("left_leg", new BoneTrack.Pose(Vec3.ZERO, new Vec3(30, 0, 0), BoneTrack.UNIT_SCALE),
                        "right_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(10, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of("right_arm", new Vec3(10, 0, 0)),
                Map.of());
        var upperLayer = new PoseLayerCompositor.LayerSample(
                SceneLayer.Config.upperBodyOverlay(1, 0.5F),
                BoneTrack.IDENTITY,
                0.0F, 1.0F,
                Map.of("right_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(90, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of("right_arm", new Vec3(30, 0, 0)),
                Map.of());
        var additiveLayer = new PoseLayerCompositor.LayerSample(
                SceneLayer.Config.additiveOverlay(2, BoneMask.RIGHT_ARM, 1.0F),
                BoneTrack.IDENTITY,
                0.0F, 1.0F,
                Map.of("right_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(5, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of("right_arm", new Vec3(4, 0, 0)),
                Map.of());
        var composed = PoseLayerCompositor.compose(List.of(additiveLayer, baseLayer, upperLayer));
        assertNear(30.0, composed.bones().get("left_leg").rotation().x, 1e-4, "Lower leg preserved from base layer");
        assertNear(55.0, composed.bones().get("right_arm").rotation().x, 1e-4,
                "right_arm = lerp(10, 90, 0.5) + 5 = 55 deg");
        assertNear(24.0, composed.bends().get("right_arm").x, 1e-4, "right_arm bend = lerp(10, 30, 0.5) + 4 = 24 deg");

        // A15/A16 Regression: ScenePacket.Start wire round-trip of SceneLayer.Config + 3-layer lower(35) + upper(45) + additive(10*0.5)=50
        SceneLayer.Config addLeftArmCfg = SceneLayer.Config.additiveOverlay(2, BoneMask.LEFT_ARM, 0.5F);
        ScenePacket.Start startWire = new ScenePacket.Start(
                new SceneId("test:layer.animation.json", "animation.layer"), 1, false,
                PlaybackOptions.CameraMode.AUTO, false, false, false,
                List.of(new ScenePacket.Role(1, null, null, false, Map.of())),
                SceneBlend.Config.NONE, 1.0, 20, null, addLeftArmCfg);
        ScenePacket pktOut = new ScenePacket(UUID.randomUUID(), startWire,
                new ScenePacket.Frame(0.0, false, List.of(BoneTrack.IDENTITY), 1, 1L, (short) 0, 1.0F, 0L));
        FriendlyByteBuf layerBuf = new FriendlyByteBuf(Unpooled.buffer());
        pktOut.write(layerBuf);
        ScenePacket pktIn = ScenePacket.read(layerBuf);
        SceneLayer.Config decodedLayer = pktIn.start().layer();
        assertTrue(decodedLayer.layerOrder() == 2 && decodedLayer.mode() == SceneLayer.BlendMode.ADDITIVE,
                "ScenePacket.Start preserves SceneLayer order & ADDITIVE mode over wire");
        assertNear(0.5, decodedLayer.weight(), 1e-5, "ScenePacket.Start preserves layer weight=0.5");
        assertTrue(decodedLayer.mask().includesBone("left_arm") && !decodedLayer.mask().includesBone("left_leg"),
                "ScenePacket.Start preserves BoneMask.LEFT_ARM");

        var lower35 = new PoseLayerCompositor.LayerSample(
                new SceneLayer.Config(0, SceneLayer.BlendMode.OVERRIDE, BoneMask.LOWER_BODY, 1.0F, false),
                BoneTrack.IDENTITY, 1.0F, 1.0F,
                Map.of("left_leg", new BoneTrack.Pose(Vec3.ZERO, new Vec3(35, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of(), Map.of());
        var upper45 = new PoseLayerCompositor.LayerSample(
                new SceneLayer.Config(1, SceneLayer.BlendMode.OVERRIDE, BoneMask.UPPER_BODY, 1.0F, false),
                BoneTrack.IDENTITY, 0.0F, 1.0F,
                Map.of("left_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(45, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of(), Map.of());
        var addLeft5 = new PoseLayerCompositor.LayerSample(
                decodedLayer, BoneTrack.IDENTITY, 0.0F, 1.0F,
                Map.of("left_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(10, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of(), Map.of());
        var triComposed = PoseLayerCompositor.compose(List.of(addLeft5, upper45, lower35));
        assertNear(35.0, triComposed.bones().get("left_leg").rotation().x, 1e-4, "Multi-layer snapshot retains left_leg=35 deg");
        assertNear(50.0, triComposed.bones().get("left_arm").rotation().x, 1e-4, "Multi-layer snapshot composes left_arm=45+10*0.5=50 deg");

        // A17: CompositeSceneRuntime (SEQUENCE + NESTED parent/child cancel cascade)
        SceneId stepA = new SceneId("test:comp.animation.json", "animation.a");
        SceneId stepB = new SceneId("test:comp.animation.json", "animation.b");
        AtomicInteger launchCount = new AtomicInteger();
        List<FakeHandle> created = new ArrayList<>();
        CompositeSceneRuntime seq = new CompositeSceneRuntime(
                SceneComposition.sequence(stepA, stepB), null, null, PlaybackOptions.DEFAULT,
                (subj, id, bind, opts) -> {
                    launchCount.incrementAndGet();
                    FakeHandle h = new FakeHandle(id);
                    created.add(h);
                    return h;
                });
        seq.start();
        assertTrue(launchCount.get() == 1 && seq.status() == SceneComposition.Handle.Status.RUNNING, "Step 1 launched");
        created.get(0).state = SceneHandle.State.FINISHED;
        seq.tick(0.05);
        assertTrue(launchCount.get() == 2 && seq.completedStepCount() == 1, "Step 2 launched after step 1 finished");
        created.get(1).state = SceneHandle.State.FINISHED;
        seq.tick(0.05);
        assertTrue(seq.status() == SceneComposition.Handle.Status.FINISHED && seq.completedStepCount() == 2,
                "Sequence finished cleanly");

        List<FakeHandle> nestedHandles = new ArrayList<>();
        CompositeSceneRuntime nested = new CompositeSceneRuntime(
                SceneComposition.nested(
                        SceneComposition.Step.of(stepA),
                        List.of(SceneComposition.Step.layered("child", stepB, SceneLayer.Config.upperBodyOverlay(1, 1.0F), 0.1))),
                null, null, PlaybackOptions.DEFAULT,
                (subj, id, bind, opts) -> {
                    FakeHandle h = new FakeHandle(id);
                    nestedHandles.add(h);
                    return h;
                });
        nested.start();
        nested.tick(0.15);
        assertTrue(nestedHandles.size() == 2, "Nested child launched after 0.1s delay");
        nestedHandles.get(0).state = SceneHandle.State.FINISHED;
        nested.tick(0.05);
        assertTrue(nested.status() == SceneComposition.Handle.Status.FINISHED
                && nestedHandles.get(1).state == SceneHandle.State.CANCELLED,
                "Parent finish cascades cancellation to remaining child overlay");
        pass("BoneMasksLayerCompositorAndSceneComposition");
    }

    private static void testReloadMigrationDisplayVanillaRigCameraAndExternalPose() {
        // A19: SceneReloadMigrator
        String jsonV1 = """
                {
                  "format_version": "1.8.0",
                  "animations": { "animation.reload.demo": { "animation_length": 2.0, "bones": {}, "timeline": { "0.5": "hit" } } },
                  "interactive_animation:interactions": {
                    "animation.reload.demo": {
                      "participants": [ { "role": "actor", "type": "entity", "id": "minecraft:player", "bones": {} } ]
                    }
                  }
                }""";
        String jsonV2 = """
                {
                  "format_version": "1.8.0",
                  "animations": { "animation.reload.demo": { "animation_length": 3.0, "bones": {}, "timeline": { "0.5": "hit", "1.5": "end" } } },
                  "interactive_animation:interactions": {
                    "animation.reload.demo": {
                      "participants": [ { "role": "actor", "type": "entity", "id": "minecraft:player", "bones": {} } ]
                    }
                  }
                }""";
        String jsonIncompatible = """
                {
                  "format_version": "1.8.0",
                  "animations": { "animation.reload.demo": { "animation_length": 3.0, "bones": {} } },
                  "interactive_animation:interactions": {
                    "animation.reload.demo": {
                      "participants": [
                        { "role": "actor", "type": "entity", "id": "minecraft:player", "bones": {} },
                        { "role": "target", "type": "entity", "id": "minecraft:zombie", "bones": {} }
                      ]
                    }
                  }
                }""";
        SceneId rid = new SceneId("test:reload.animation.json", "animation.reload.demo");
        SceneDefinition d1 = SceneReader.read(rid.file(), new StringReader(jsonV1)).get(rid);
        SceneDefinition d2 = SceneReader.read(rid.file(), new StringReader(jsonV2)).get(rid);
        SceneDefinition dBad = SceneReader.read(rid.file(), new StringReader(jsonIncompatible)).get(rid);

        var migOk = SceneReloadMigrator.plan(d1, d2, 1.0);
        assertTrue(migOk.compatibility() == SceneReloadMigrator.Compatibility.MIGRATABLE
                && migOk.migratedMarkerIndex() == 1 && !migOk.shouldFinishImmediately(),
                "Compatible hot-reload preserves elapsed time and advances marker index");
        var migBad = SceneReloadMigrator.plan(d1, dBad, 1.0);
        assertTrue(!migBad.canMigrateInPlace() && migBad.compatibility() == SceneReloadMigrator.Compatibility.INCOMPATIBLE,
                "Role topology mismatch triggers safe abort");
        assertTrue(!SceneReloadMigrator.plan(d1, null, 1.0).canMigrateInPlace(), "Removed definition aborts safely");

        // A20: DisplayEntityDriver Transformation math + VanillaEntityRigAdapter
        Transformation tr = DisplayEntityDriver.toTransformation(
                new BoneTrack.Pose(new Vec3(1.0, 2.0, -0.5), new Vec3(0.0, 90.0, 0.0), new Vec3(2.0, 1.5, 0.5)));
        Vector3f trPos = tr.getMatrix().getTranslation(new Vector3f());
        Vector3f trScale = tr.getMatrix().getScale(new Vector3f());
        Vector3f rotatedZ = tr.getMatrix().transformDirection(new Vector3f(0.0F, 0.0F, 1.0F));
        assertNear(1.0, trPos.x(), 1e-4, "Display translation.x");
        assertNear(2.0, trScale.x(), 1e-4, "Display scale.x");
        assertNear(0.5, rotatedZ.x(), 1e-4, "Display 90 deg Y rotation maps +Z to +X (scaled by z=0.5)");
        assertNear(0.0, rotatedZ.z(), 1e-4, "Display 90 deg Y rotation zeroes Z component");

        Map<String, String> quadrupedRig = Map.of("body", "QUAD_BODY", "left_front_leg", "QUAD_FL");
        assertTrue("QUAD_BODY".equals(VanillaEntityRigAdapter.resolveBone("torso", quadrupedRig::get)),
                "VanillaEntityRigAdapter remaps torso -> body");
        assertTrue("QUAD_FL".equals(VanillaEntityRigAdapter.resolveBone("left_arm", quadrupedRig::get)),
                "VanillaEntityRigAdapter remaps left_arm -> left_front_leg for quadrupeds");

        // A21: CameraCollisionSolver & CameraRecoveryBlender
        Vec3 pulled = CameraCollisionSolver.resolveWithClipper(
                new Vec3(0, 1.6, 0), new Vec3(0, 1.6, -4.0), 0.2, (a, b) -> 0.5);
        assertNear(-1.8, pulled.z, 1e-4, "Camera pulled forward out of wall at z=-2.0 with 0.2 margin -> z=-1.8");
        Vec3 clearCam = CameraCollisionSolver.resolveWithClipper(
                new Vec3(0, 1.6, 0), new Vec3(0, 1.6, -4.0), 0.2, (a, b) -> 1.0);
        assertNear(-4.0, clearCam.z, 1e-4, "Unobstructed camera remains at desired position");

        CameraRecoveryBlender recovery = new CameraRecoveryBlender();
        recovery.setDurationSeconds(0.2);
        recovery.recordActive(new Vec3(0, 10, 0), new Quaternionf().rotationY((float) Math.toRadians(90)));
        Quaternionf rot = new Quaternionf();
        Vector3f fwd = new Vector3f(), up = new Vector3f(), left = new Vector3f();
        Vec3 startRec = recovery.applyRecoveryIfNeeded(new Vec3(0, 0, 0), rot, fwd, up, left, 0.0);
        assertNear(10.0, startRec.y, 1e-4, "Recovery starts at last scene camera position");
        recovery.tick(0.1);
        Vec3 midRec = recovery.applyRecoveryIfNeeded(new Vec3(0, 0, 0), rot, fwd, up, left, 0.0);
        assertTrue(midRec.y > 0.5 && midRec.y < 9.5, "Recovery smoothly blends mid-way toward vanilla eye");
        recovery.tick(0.15);
        assertTrue(!recovery.isRecovering(), "Recovery completes cleanly");

        // A22: ExternalPoseBridgeRegistry & ExternalPoseCollaborator
        ExternalPoseBridgeRegistry.clear();
        ExternalPoseBridgeRegistry.register("broken_mod", 100, (e, pt) -> { throw new RuntimeException("bad bridge"); });
        ExternalPoseBridgeRegistry.register("kbr_lite", 50, (e, pt) -> new ExternalPoseBridgeRegistry.ExternalPose(
                "kbr_lite", Map.of("right_arm", new BoneTrack.Pose(Vec3.ZERO, new Vec3(20, 0, 0), BoneTrack.UNIT_SCALE)),
                Map.of("right_arm", new Vec3(0, 10, 0))));
        var extBlended = ExternalPoseCollaborator.blendWithExternal(
                new BoneTrack.Pose(Vec3.ZERO, new Vec3(20, 0, 0), BoneTrack.UNIT_SCALE),
                new BoneTrack.Pose(Vec3.ZERO, new Vec3(60, 0, 0), BoneTrack.UNIT_SCALE), 0.5F);
        assertNear(40.0, extBlended.rotation().x, 1e-4, "ExternalPoseCollaborator blends external & AnimCue pose");
        var bendBlended = ExternalPoseCollaborator.blendBendWithExternal(new Vec3(0, 10, 0), new Vec3(0, 30, 0), 0.5F);
        assertNear(20.0, bendBlended.y, 1e-4, "ExternalPoseCollaborator blends external & AnimCue bend");
        ExternalPoseBridgeRegistry.clear();
        pass("ReloadMigrationDisplayVanillaRigCameraAndExternalPose");
    }

    private static void testCommonEcosystemContractsAndPerfBudget() {
        // C04: CoordinateSemantics
        assertNear(1.0, CoordinateSemantics.pixelsToBlocks(new Vec3(16, 0, 0)).x, 1e-6, "16px == 1 block");
        assertNear(1.0, CoordinateSemantics.entityYawForward(0.0).z, 1e-6, "yaw=0 faces +Z");
        assertNear(-1.0, CoordinateSemantics.entityYawForward(90.0).x, 1e-6, "yaw=90 faces -X");
        assertNear(-90.0, CoordinateSemantics.wrapDegrees(270.0), 1e-6, "wrapDegrees(270) == -90");

        // C07: SceneId DataFixerUpper Codec round-trip
        SceneId original = new SceneId("animcue:demo/combo.animation.json", "animation.demo.finisher");
        var encoded = SceneId.CODEC.encodeStart(JsonOps.INSTANCE, original).result().orElseThrow();
        SceneId decoded = SceneId.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertTrue(original.equals(decoded), "SceneId.CODEC round-trips cleanly");
        assertTrue(SceneId.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonPrimitive("invalid_no_hash")).result().isEmpty(),
                "SceneId.CODEC rejects malformed string");

        // C15: SceneDiagnostics counters
        SceneDiagnostics.resetCounters();
        SceneDiagnostics.recordFrameSent();
        SceneDiagnostics.recordFrameSuppressed();
        SceneDiagnostics.recordFrameSuppressed();
        SceneDiagnostics.recordFrameSuppressed();
        var diag = SceneDiagnostics.snapshot();
        assertNear(0.75, diag.deltaSuppressionRatio(), 1e-5, "Delta suppression ratio 3/4 == 0.75");

        // C16: SceneCapabilities cross-version discovery
        SceneCapabilities.clear();
        var customCap = SceneCapabilities.token("animcue:test_cap", String.class, Integer.class);
        SceneCapabilities.register(customCap, "low", 10, (target, ctx) -> 1);
        SceneCapabilities.register(customCap, "high", 50, (target, ctx) -> 42);
        assertTrue(SceneCapabilities.query(customCap, "entity", "ctx").orElse(0) == 42, "Highest priority capability wins");
        assertTrue(SceneCapabilities.query(SceneCapabilities.DIAGNOSTICS, null, null).isPresent(), "Built-in DIAGNOSTICS capability resolves");
        SceneCapabilities.clear();

        // PALMore player particle compat gate & namespace extraction
        assertTrue("phantom_blade_lumen".equals(
                com.kltyton.interactiveanimation.scene.playback.PalMoreParticleCompat
                        .extractNamespace("phantom_blade_lumen:combat/trail_yanyuedao_heavy")),
                "PALMore namespace extraction matches effect namespace");
        assertTrue(com.kltyton.interactiveanimation.scene.playback.PalMoreParticleCompat.extractNamespace("no_colon").isEmpty(),
                "PALMore namespace extraction returns empty without colon");
        assertTrue(!com.kltyton.interactiveanimation.scene.playback.PalMoreParticleCompat.handlesPlayer(null),
                "PALMore handlesPlayer rejects null entity safely");
        assertTrue(!com.kltyton.interactiveanimation.api.SceneEffects.spawnParticle(
                null, null, null, Vec3.ZERO, "phantom_blade_lumen:combat/trail_yanyuedao_heavy",
                "right_item", "follow=true; rotate=true; scale=1.0", 0.30, 1, 0.0),
                "SceneEffects locator/handle overload handles null level safely");

        // C08: Performance regression budget (10,000 pose compositions + delta quantizations < 2000ms)
        long t0 = System.nanoTime();
        var layerA = new PoseLayerCompositor.LayerSample(SceneLayer.Config.BASE, BoneTrack.IDENTITY, 1.0F, 1.0F,
                Map.of("head", BoneTrack.IDENTITY, "right_arm", BoneTrack.IDENTITY), Map.of(), Map.of());
        var layerB = new PoseLayerCompositor.LayerSample(SceneLayer.Config.upperBodyOverlay(1, 0.5F), BoneTrack.IDENTITY, 0.0F, 1.0F,
                Map.of("right_arm", BoneTrack.IDENTITY), Map.of(), Map.of());
        List<PoseLayerCompositor.LayerSample> pair = List.of(layerA, layerB);
        List<BoneTrack.Pose> poses = List.of(BoneTrack.IDENTITY, BoneTrack.IDENTITY);
        for (int i = 0; i < 10_000; i++) {
            PoseLayerCompositor.compose(pair);
            DeltaFrameCodec.quantize(poses);
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(elapsedMs < 2000L, "10k compose+quantize exceeded perf budget: " + elapsedMs + "ms");
        pass("CommonEcosystemContractsAndPerfBudget");
    }

    private static void testLocalTimeScaleAndDynamicPlaybackRate() {
        // 1. TickRateClock dual-axis separation: host TickRate × scene local time scale + zero-lag preview
        TickRateClock slowedClock = new TickRateClock(TickRateClock.Mode.TICK_RATE_AWARE, 0.0);
        TickRateClock normalClock = new TickRateClock(TickRateClock.Mode.TICK_RATE_AWARE, 0.0);

        // Frame-0 preview records live slow-mo rate without advancing elapsedSeconds
        float frame0Rate = slowedClock.previewEffectiveRate(20.0F, false, false, 0.4);
        assertNear(0.4, frame0Rate, 1e-6, "Frame-0 preview must report live 0.4x rate");
        assertNear(0.0, slowedClock.elapsedSeconds(), 1e-6, "Frame-0 preview must not advance elapsedSeconds");

        // Slowed scene (0.4x) vs unaffected concurrent scene (1.0x) on a normal 20 TPS server
        double dtSlow1 = slowedClock.advance(20.0F, false, false, 50_000_000L, 0.4);
        double dtNorm1 = normalClock.advance(20.0F, false, false, 50_000_000L, 1.0);
        assertNear(0.02, dtSlow1, 1e-6, "0.4x local scale advances 0.02s per 20 TPS tick");
        assertNear(0.4, slowedClock.effectivePlaybackRate(), 1e-6, "0.4x effective playback rate");
        assertNear(0.05, dtNorm1, 1e-6, "Unrelated concurrent scene remains strictly at 1.0x");

        // Hitstop / local pause (0.0x) preserves exact phase without freezing host world
        double dtPause = slowedClock.advance(20.0F, false, false, 100_000_000L, 0.0);
        assertNear(0.0, dtPause, 1e-6, "0.0x hitstop pauses scene progression");
        assertNear(0.0, slowedClock.effectivePlaybackRate(), 1e-6, "0.0x reports zero effective rate");
        assertNear(0.02, slowedClock.elapsedSeconds(), 1e-6, "Phase preserved identically across hitstop");

        // Smooth resume (0.0x -> 1.0x) and haste (2.0x) continue monotonically from exact phase
        double dtResume = slowedClock.advance(20.0F, false, false, 150_000_000L, 1.0);
        assertNear(0.05, dtResume, 1e-6, "Resume restores 0.05s/tick");
        assertNear(0.07, slowedClock.elapsedSeconds(), 1e-6, "Phase continues monotonically after resume");
        double dtHaste = slowedClock.advance(20.0F, false, false, 200_000_000L, 2.0);
        assertNear(0.10, dtHaste, 1e-6, "2.0x haste advances 0.10s/tick");
        assertNear(0.17, slowedClock.elapsedSeconds(), 1e-6, "Phase advances to 0.17s");

        // Multiplicative composition with host /tick rate 10 (0.5 host × 0.4 local = 0.2 effective)
        slowedClock.advance(10.0F, false, false, 300_000_000L, 0.4);
        assertNear(0.2, slowedClock.effectivePlaybackRate(), 1e-6, "Host 0.5x × local 0.4x == 0.2x effective rate");
        assertNear(0.0, slowedClock.advance(10.0F, true, false, 400_000_000L, 0.4), 1e-6, "Host /tick freeze overrides local scale");

        // Validation & defensive provider sanitization
        assertThrows(() -> TickRateClock.validateTimeScale(-0.1), "Negative explicit playbackRate rejected");
        assertThrows(() -> TickRateClock.validateTimeScale(Double.NaN), "NaN explicit playbackRate rejected");
        assertNear(1.0, TickRateClock.sanitizeProviderScale(Double.NaN), 1e-6, "NaN provider output neutralized to 1.0");
        assertNear(1.0, TickRateClock.sanitizeProviderScale(-2.0), 1e-6, "Negative provider output neutralized to 1.0");
        assertNear(TickRateClock.MAX_TIME_SCALE, TickRateClock.sanitizeProviderScale(999.0), 1e-6, "Excessive scale clamped");

        // 2. PlaybackOptions fluent API + backward compatibility
        PlaybackOptions slowedOpts = PlaybackOptions.DEFAULT
                .playbackRate(0.4)
                .timeScale(scene -> 0.5);
        assertNear(0.4, slowedOpts.advanced().playbackRate(), 1e-6, "PlaybackOptions.playbackRate stored");
        assertTrue(slowedOpts.advanced().timeScaleProvider() != null, "PlaybackOptions.timeScale stored");
        assertNear(1.0, PlaybackOptions.DEFAULT.advanced().playbackRate(), 1e-6, "Default playbackRate remains 1.0");
        assertThrows(() -> PlaybackOptions.DEFAULT.playbackRate(-1.0), "PlaybackOptions rejects negative rate");

        // 3. TimeScaleRegistry & reusable role/participant factories (null/safe guards)
        TimeScaleRegistry.clear();
        assertNear(1.0, TimeScaleRegistry.resolve(null), 1e-6, "Null entity resolves neutral 1.0");
        assertNear(1.0, TimeScaleRegistry.forRole("receiver").applyAsDouble(new FakeHandle(
                new SceneId("test:ts.json", "anim.a"))), 1e-6, "Unbound role resolves neutral 1.0");
        assertNear(1.0, TimeScaleRegistry.forAllParticipants().applyAsDouble(new FakeHandle(
                new SceneId("test:ts.json", "anim.a"))), 1e-6, "Empty participant set resolves neutral 1.0");
        TimeScaleRegistry.register("test:slow", 50, e -> 0.5);
        TimeScaleRegistry.register("test:broken", 100, e -> { throw new RuntimeException("boom"); });
        assertTrue(TimeScaleRegistry.providerCount() == 2, "TimeScaleRegistry registered 2 providers");
        TimeScaleRegistry.unregister("test:broken");
        assertTrue(TimeScaleRegistry.providerCount() == 1, "TimeScaleRegistry unregistered provider");
        TimeScaleRegistry.clear();

        // 4. ClientTimelineCompensator strict monotonicity on sharp slow-mo / hitstop entry with RTT lead
        ClientTimelineCompensator comp = new ClientTimelineCompensator(2.0, 1.0, 0.15);
        assertTrue(!comp.onAuthoritativeFrame(1, 0.50, false, (short) 60, 1.0F), "Initial frame no snap");
        assertNear(0.56, comp.renderedSeconds(), 1e-6, "Initial lead puts renderedSeconds at 0.56s");
        // Hit lands: server drops rate 1.0 -> 0.0 (hitstop) at serverSeconds=0.52 (lead shrinks to 0 -> target=0.52 < 0.56)
        boolean hitstopSnap = comp.onAuthoritativeFrame(2, 0.52, false, (short) 60, 0.0F);
        assertTrue(!hitstopSnap, "Hitstop entry with small RTT lead delta must NOT snap");
        assertNear(0.56, comp.renderedSeconds(), 1e-6, "Hitstop entry must hold phase without backward twitch");
        comp.advanceTick(0.05);
        assertNear(0.56, comp.renderedSeconds(), 1e-6, "Paused tick keeps renderedSeconds strictly steady");
        // Transition to 0.1x slow-motion: shrinking extrapolation horizon must NEVER rewind renderedSeconds
        comp.onAuthoritativeFrame(3, 0.53, false, (short) 60, 0.1F);
        double beforeSlowTick = comp.renderedSeconds();
        comp.advanceTick(0.05);
        assertTrue(comp.renderedSeconds() >= beforeSlowTick - 1e-9,
                "Slow-mo entry must remain monotonic: before=" + beforeSlowTick + " after=" + comp.renderedSeconds());
        assertTrue(comp.sampleSeconds(0.0F) >= beforeSlowTick - 1e-9
                && comp.sampleSeconds(0.5F) >= comp.sampleSeconds(0.0F) - 1e-9
                && comp.sampleSeconds(1.0F) >= comp.sampleSeconds(0.5F) - 1e-9,
                "Sub-tick sampleSeconds must remain C0-continuous and monotonic during slow-mo");
        // Recovery back to 1.0x smoothly tracks forward
        comp.onAuthoritativeFrame(4, 0.58, false, (short) 60, 1.0F);
        double beforeResumeTick = comp.renderedSeconds();
        comp.advanceTick(0.05);
        assertTrue(comp.renderedSeconds() > beforeResumeTick + 0.04,
                "Recovery to 1.0x resumes normal forward progression");

        // 5. DeltaFrameCodec immediate rate transmission + stale-safe heartbeat during pause
        DeltaFrameCodec codec = new DeltaFrameCodec(1.0e-5, 0.04, 1.0e-4, 3);
        UUID viewer = UUID.randomUUID();
        List<BoneTrack.Pose> pose = List.of(BoneTrack.IDENTITY);
        assertTrue(codec.shouldTransmit(viewer, new ScenePacket.Frame(0.20, false, pose, 1, 10L, (short) 0, 1.0F, 0L), false), "Initial");
        assertTrue(codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 2, 11L, (short) 0, 0.4F, 0L), false), "1.0 -> 0.4 transmits immediately");
        assertTrue(codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 3, 12L, (short) 0, 0.0F, 0L), false), "0.4 -> 0.0 transmits immediately");
        assertTrue(!codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 4, 13L, (short) 0, 0.0F, 0L), false), "Paused tick 1 suppressed");
        assertTrue(!codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 5, 14L, (short) 0, 0.0F, 0L), false), "Paused tick 2 suppressed");
        assertTrue(!codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 6, 15L, (short) 0, 0.0F, 0L), false), "Paused tick 3 suppressed");
        assertTrue(codec.shouldTransmit(viewer, new ScenePacket.Frame(0.22, false, pose, 7, 16L, (short) 0, 0.0F, 0L), false), "Paused heartbeat transmits before stale timeout");
        assertTrue(codec.shouldTransmit(viewer, new ScenePacket.Frame(0.27, false, pose, 8, 17L, (short) 0, 1.0F, 0L), false), "0.0 -> 1.0 resume transmits immediately");

        // 6. CompositeSceneRuntime delay scaling & child handle rate propagation
        SceneId parentId = new SceneId("test:comp_rate.json", "animation.parent");
        SceneId childId = new SceneId("test:comp_rate.json", "animation.child");
        List<FakeHandle> compHandles = new ArrayList<>();
        CompositeSceneRuntime compRt = new CompositeSceneRuntime(
                SceneComposition.nested(
                        SceneComposition.Step.of(parentId),
                        List.of(SceneComposition.Step.layered("child", childId, SceneLayer.Config.upperBodyOverlay(1, 1.0F), 0.10))),
                null, null, PlaybackOptions.DEFAULT.playbackRate(0.5),
                (subj, id, bind, opts) -> {
                    FakeHandle h = new FakeHandle(id);
                    h.rate = opts.advanced().playbackRate();
                    compHandles.add(h);
                    return h;
                });
        compRt.start();
        assertTrue(compHandles.size() == 1 && Math.abs(compHandles.get(0).rate - 0.5) < 1e-6, "Parent inherits 0.5x rate");
        compRt.tick(0.10); // 0.10 * 0.5 = 0.05s < 0.10s delay -> child must NOT launch yet!
        assertTrue(compHandles.size() == 1, "Slowed 0.5x composite delays child launch proportionally");
        compRt.setPlaybackRate(0.25);
        assertNear(0.25, compHandles.get(0).rate, 1e-6, "Composite.setPlaybackRate propagates to active child handles");
        compRt.tick(0.20); // 0.05 + 0.20 * 0.25 = 0.10s -> child launches with overridden 0.25x rate!
        assertTrue(compHandles.size() == 2 && Math.abs(compHandles.get(1).rate - 0.25) < 1e-6,
                "Newly launched composite child receives updated 0.25x rate");

        // 7. SceneStateMachineRuntime pause (dt=0.0) does not advance elapsed or QTE hold timers
        var holdQte = new SceneStateMachine.QteWindow("hold", "guard", SceneStateMachine.QteMode.HOLD_DURATION,
                0.0, 2.0, 0.2, "ok", "fail", 0.1, SceneBlend.Curve.LINEAR);
        var holdState = new SceneStateMachine.StateNode("hold", parentId, SceneStateMachine.PlaybackMode.ONCE,
                0, 1.0, List.of(holdQte), List.of());
        var fsm = new SceneStateMachineRuntime(new SceneStateMachine.Definition("hold", Map.of("hold", holdState)));
        fsm.onClientInput("guard", SceneClientPacket.InputAction.HOLD, 0.1);
        fsm.tick(0.0, 0.1, null, Map.of());
        assertNear(0.0, fsm.stateElapsedSeconds(), 1e-6, "Paused tick (dt=0) does not advance FSM elapsedSeconds");
        assertNear(0.0, fsm.qteProgress("hold"), 1e-6, "Paused tick (dt=0) does not advance QTE hold progress");
        fsm.tick(0.02, 0.12, null, Map.of());
        assertNear(0.02, fsm.stateElapsedSeconds(), 1e-6, "Slowed tick (dt=0.02) scales FSM elapsedSeconds");
        assertNear(0.02, fsm.qteProgress("hold"), 1e-6, "Slowed tick (dt=0.02) scales QTE hold progress");
        pass("LocalTimeScaleAndDynamicPlaybackRate");
    }

    private static void testHighFpsSmoothInterpolationAndZero20HzStutter() {
        // 1. 120 FPS (6 sub-frames per tick) C0 continuity + exact PoseHistoryBuffer interpolation (zero extrapolation!)
        var comp = new ClientTimelineCompensator(5.0, 1.0, ClientTimelineCompensator.DEFAULT_MAX_EXTRAPOLATION, true);
        var history = new PoseHistoryBuffer();

        // Tick 0: initial frame at t=0.00
        BoneTrack.Pose p0 = new BoneTrack.Pose(new Vec3(0.0, 64.0, 0.0), new Vec3(0.0, 175.0, 0.0), BoneTrack.UNIT_SCALE);
        history.offer(1, 0.0, false, List.of(p0), 0L);
        comp.onAuthoritativeFrame(1, 0.0, false, (short) 0, 1.0F);
        comp.advanceTick(0.05); // Initial hold keeps [0.00, 0.00]
        assertNear(0.0, comp.sampleSeconds(0.0F), 1e-9, "Initial tick start at 0.0");
        assertNear(0.0, comp.sampleSeconds(1.0F), 1e-9, "Initial tick holds at 0.0 until second sample arrives");

        double prevTickEndTime = comp.sampleSeconds(1.0F);
        double prevFrameX = p0.position().x;
        // Simulate 10 ticks of accelerating curved motion with yaw crossing +175 -> -175 seam!
        for (int tick = 1; tick <= 10; tick++) {
            double serverT = tick * 0.05;
            double x = serverT * serverT * 4.0; // Non-linear acceleration!
            double yaw = 175.0 + tick * 2.0;    // Crosses 180 -> -180 seam!
            if (yaw > 180.0) yaw -= 360.0;
            BoneTrack.Pose pose = new BoneTrack.Pose(new Vec3(x, 64.0, 0.0), new Vec3(0.0, yaw, 0.0), BoneTrack.UNIT_SCALE);
            history.offer(tick + 1, serverT, false, List.of(pose), 0L);
            boolean snapped = comp.onAuthoritativeFrame(tick + 1, serverT, false, (short) 0, 1.0F);
            assertTrue(!snapped, "Normal playback must never snap at tick " + tick);
            comp.advanceTick(0.05);

            // Verify exact C0 continuity across tick boundary!
            double tickStart = comp.sampleSeconds(0.0F);
            assertNear(prevTickEndTime, tickStart, 1e-9, "Zero tick-boundary discontinuity at tick " + tick);
            // Verify entire render interval lies strictly inside PoseHistoryBuffer (zero future extrapolation!)
            assertTrue(comp.sampleSeconds(1.0F) <= history.latest().seconds() + 1e-9,
                    "Render interval must remain inside authoritative history at tick " + tick);

            // Simulate 6 render frames per tick (120 FPS)
            for (int f = 0; f <= 6; f++) {
                float pt = f / 6.0F;
                double t = comp.sampleSeconds(pt);
                BoneTrack.Pose sampled = history.sampleRole(0, t, comp.maxExtrapolationSeconds());
                assertTrue(sampled.position().x >= prevFrameX - 1e-9,
                        "Position X must be strictly monotonic at 120 FPS (no 20 Hz sawtooth jump back)");
                prevFrameX = sampled.position().x;
            }
            // Verify entity xo->pos lerp equals actor pose!
            Vec3 xo = history.sampleRole(0, comp.sampleSeconds(0.0F), comp.maxExtrapolationSeconds()).position();
            Vec3 pos = history.sampleRole(0, comp.sampleSeconds(1.0F), comp.maxExtrapolationSeconds()).position();
            Vec3 midEntity = xo.lerp(pos, 0.5);
            Vec3 midActor = history.sampleRole(0, comp.sampleSeconds(0.5F), comp.maxExtrapolationSeconds()).position();
            assertNear(midActor.x, midEntity.x, 1e-6, "Entity getPosition(0.5) matches ClientActor pose exactly");

            prevTickEndTime = comp.sampleSeconds(1.0F);
        }

        // 2. DeltaFrameCodec 4-tick stationary suppression must NOT brake PLL or freeze clock!
        double beforeSuppress = comp.renderedSeconds();
        for (int suppressed = 0; suppressed < 4; suppressed++) {
            double expectedStart = comp.sampleSeconds(1.0F);
            comp.advanceTick(0.05);
            assertNear(expectedStart, comp.sampleSeconds(0.0F), 1e-9, "C0 continuity during delta suppression");
            assertNear(0.05, comp.renderedSeconds() - expectedStart, 1e-6,
                    "Delta-suppressed tick must advance at exact 1.000x (zero PLL braking!)");
        }
        assertNear(beforeSuppress + 0.20, comp.renderedSeconds(), 1e-6, "4 suppressed ticks advanced full 0.20s");
        // Heartbeat arrives at +0.25s: zero snap, smooth continuity!
        double heartbeatT = beforeSuppress + 0.25;
        boolean hbSnap = comp.onAuthoritativeFrame(16, heartbeatT, false, (short) 0, 1.0F);
        assertTrue(!hbSnap, "Heartbeat after 4 suppressed ticks must not snap");
        // Mid-tick arrival check: before advanceTick, sampleSeconds(0.5F) must NOT have jumped!
        assertNear(beforeSuppress + 0.175, comp.sampleSeconds(0.5F), 1e-6, "Mid-tick packet arrival must not pop render frame");
        comp.advanceTick(0.05);
        assertNear(heartbeatT, comp.renderedSeconds(), 1e-6, "Heartbeat tick aligns seamlessly to server time");

        // 3. PoseHistoryBuffer shortest-arc yaw across +175 -> -175 seam (midpoint must be +-180, never 0!)
        var yawBuf = new PoseHistoryBuffer();
        yawBuf.offer(1, 0.0, false, List.of(new BoneTrack.Pose(Vec3.ZERO, new Vec3(0, 175, 0), BoneTrack.UNIT_SCALE)), 0L);
        yawBuf.offer(2, 0.05, false, List.of(new BoneTrack.Pose(Vec3.ZERO, new Vec3(0, -175, 0), BoneTrack.UNIT_SCALE)), 0L);
        double midYaw = yawBuf.sampleRole(0, 0.025, 0.30).rotation().y;
        assertTrue(Math.abs(Math.abs(midYaw) - 180.0) < 1e-3,
                "Shortest-arc root yaw interpolation across +-180 seam must be +-180, got " + midYaw);
        double extrapYaw = yawBuf.sampleRole(0, 0.075, 0.30).rotation().y;
        assertTrue(extrapYaw < -165.0 && extrapYaw > -180.0,
                "Shortest-arc root yaw extrapolation across +-180 seam must continue past -175, got " + extrapYaw);
        pass("HighFpsSmoothInterpolationAndZero20HzStutter");
    }

    private static final class FakeHandle implements SceneHandle {
        final SceneId id;
        State state = State.PLAYING;
        double rate = 1.0;
        FakeHandle(SceneId id) { this.id = id; }
        @Override public State state() { return state; }
        @Override public SceneId sceneId() { return id; }
        @Override public Map<String, com.kltyton.interactiveanimation.api.AlignmentResult> alignmentResults() { return Map.of(); }
        @Override public Object binding(String role) { return null; }
        @Override public void cancel() { this.state = State.CANCELLED; }
        @Override public void useWorldCoordinates(String role) {}
        @Override public void follow(String role, net.minecraft.world.entity.Entity carrier) {}
        @Override public void setPlaybackRate(double nextRate) { this.rate = nextRate; }
        @Override public double playbackRate() { return rate; }
    }

    private static void pass(String name) {
        passed++;
        System.out.println("PASS " + name);
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) throw new AssertionError("Assertion failed: " + message);
    }

    private static void assertNear(double expected, double actual, double tol, String message) {
        if (Math.abs(expected - actual) > tol || !Double.isFinite(actual)) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual + " tol=" + tol);
        }
    }

    private static void assertThrows(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException: " + message);
    }
}
