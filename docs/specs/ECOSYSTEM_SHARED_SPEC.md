# Shared Ecosystem Technical Specification (C01–C16)

This document records the shared cross-project conventions implemented on the **AnimCue (`0.4.1`)** side so that **AnimCue**, **PAL More Rotation**, **LumenFX**, and **KBR Lite** interoperate cleanly without incompatible schemas, hard dependencies, or reflection.

| ID | Direction | AnimCue `0.4.1` Implementation & Shared Contract |
| --- | --- | --- |
| **C01** | Minecraft native RenderState architecture | Modern MC `26.x` render hooks read/write `EntityRenderState` / `LivingEntityRenderState` rather than mutating live entity state during drawing. |
| **C02** | Extraction / Drawing separation | Client tick / extraction phase builds immutable pose snapshots; draw phase reads snapshots without re-sampling mutable scene graphs. |
| **C03** | Immutable state snapshots & thread safety | `RenderPoseSnapshot` (immutable record) published atomically via `RenderSnapshotStore` (`AtomicReference<Map<Integer, RenderPoseSnapshot>>`), lock-free reads via `ClientScenes.snapshot(entityId)`. |
| **C04** | Unified world / entity / model / bone coordinate semantics | `CoordinateSemantics`: World space in MC meters (`+X` East, `+Y` Up, `+Z` South, yaw clockwise around `-Y`, `yaw=0 -> +Z`); Bedrock bone space in pixels (`16 px = 1 block`, `+Y` Up, Euler degrees intrinsic `ZYX`); vanilla `ModelPart` (`+Y` Down, pivot at `y = 24 px`, radians). |
| **C05** | Unified game Tick, animation time & render interpolation | `TickRateCompat` + `TickRateClock` honoring `/tick rate`, `/tick freeze` (`rate=0.0f`), `/tick step`, bounded low-TPS catchup, monotonic `elapsedSeconds`, and `partialTick ∈ [0, 1]`. |
| **C06** | Vanilla Resource Reload lifecycle | `SceneAssets` + `SceneReloadMigrator` hot-reloads definitions safely on client/server reload without breaking compatible running scenes (preserving elapsed time, `MolangVariableStore`, bindings, leases). |
| **C07** | Vanilla Identifier, Codec, Registry | `SceneId.CODEC` (DataFixerUpper `Codec<SceneId>` formatting `namespace:path.json#animation`) + `SceneId.parse` / `tryParse`. |
| **C08** | Cross-version functional & performance regression testing | 10-target clean build (MC `1.20.1`, `1.21.1`, `26.1.2`, `26.2`, `26.3` × Fabric/Forge/NeoForge) + `AnimCueEngineSelfTest` including 10k-iteration pose composition & delta quantization perf budget assertions. |
| **C09** | Dedicated server classloading safety | Strict client/server package boundaries; automated bytecode audit guarantees zero `net.minecraft.client.*` references from server/common runtime paths. |
| **C10** | Optional dependencies & zero hard-dependency compatibility | All third-party bridges (`compileOnly`/`modCompileOnly { transitive = false }`), zero hard deps in `fabric.mod.json`/`mods.toml`/`neoforge.mods.toml`/POM, zero Jar-in-Jar, zero reflection. |
| **C11** | Unified Bone Socket & Locator spec | `SceneSocket.Transform(Vec3 position, Quaternionf orientation, Vec3 scale)` in world meters + `BoneTransformCache`; canonical lowercase underscore bone names (`head`, `body`, `torso`, `left_arm`, `right_arm`, `left_leg`, `right_leg`, `root`) with `VanillaEntityRigAdapter` camelCase/quadruped alias resolution. |
| **C12** | Unified Pose Query & Sampling spec | `ExternalPoseBridgeRegistry.ExternalPose(sourceId, Map<String, BoneTrack.Pose> bones, Map<String, Vec3> bends)` & `ExternalPoseCollaborator` for zero-reflection final pose & 3-axis bend collaboration across KBR Lite and PAL More Rotation. |
| **C13** | MoLang Query, Variable & Math semantics | Bedrock degree-based trig (`math.sin/cos/tan/atan2`), `0.0/1.0` booleans, `q.`/`query.`, `v.`/`variable.` (canonical `"variable."` prefix for cross-library public variable sync), `t.`/`temp.`, `c.`/`context.`, PAL `MochaMathExtensions` easings. |
| **C14** | Unified Keyframe Event semantics | `AuthoritativeEventLedger` idempotent key `(sessionId, epoch, CueKind, index, millis)` + `SceneEvents` structured bus (`MARKER_FIRED`, `SOUND_FIRED`, `PARTICLE_FIRED` carrying `role`, `effect`, `locator`, `script`, `seconds`, `position`). |
| **C15** | Unified Performance Stats & Debug Interface | `SceneDiagnostics.snapshot()` (lock-free atomic metrics: active scenes/snapshots, server/client tick ms, delta suppression ratio, authoritative vs duplicate events, reload migrations, bridge counts). |
| **C16** | Cross-version Capability System | `SceneCapabilities` typed token + priority provider registry (`DIAGNOSTICS`, `EXTERNAL_POSE`, `WORLD_FRAME`), identical API across Fabric/Forge/NeoForge `1.20.1`–`26.3` with zero reflection. |

## Peer Library Alignment Notes (Synced 2026-12-01)

- **LumenFX `0.4.1`**: World right-handed meters (+Y up) & unit quaternion `(x, y, z, w)`; zero-hard-dep socket registration via `VfxBoneSocketRegistry.registerProvider(id, priority, (entity, socketName, partialTick) -> SocketTransform)`, moving structures via `MovingStructureAttachment`, diagnostics/capabilities via `LumenFxDiagnostics.snapshot()` / `hasCapability(...)`.
- **KUI `1.3.2.3`**: World right-handed meters (+Y up) & unit quaternion `(rotX, rotY, rotZ, rotW)`; zero-hard-dep socket attachment via `KuiSocketAttachmentRegistry`, HUD/QTE snapshot & client `InputIntent` bridge via `KuiInteractiveHudBridge` (preserving AnimCue server authority), diagnostics/capabilities via `KuiDiagnostics.snapshot()` / `hasCapability(...)`.
