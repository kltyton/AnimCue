<div align="center">

<img src="docs/publishing/artwork/animcue-icon-256.png" width="128" alt="AnimCue Icon" />

# AnimCue (合拍)

**Shared multi-actor interactive animation runtime for Minecraft entities, items, and blocks.**

[English](README.md) | [简体中文](README_zh.md) · [Wiki (EN)](docs/wiki/Home.md) | [Wiki (中文)](docs/wiki/Home_zh.md)

</div>

---

## Overview

**AnimCue** (mod ID: `interactive_animation`) is a multi-loader, multi-version Minecraft library that plays synchronized interactive animation scenes across multiple participants—such as players, mobs, vehicles, items, blocks, and custom models—from a single Bedrock-format animation JSON file.

Author multi-participant scenes on a shared timeline (including root displacement, bone transforms, bend curves, camera tracks, and timeline markers), then trigger them from server or client code with automatic spatial alignment, movement/AI control leases, and multiplayer synchronization.

- **Mod ID**: `interactive_animation`
- **License**: [LGPL-3.0-or-later](LICENSE)
- **Showcase Addon**: [Superb Warfare: Boarding](https://github.com/kltyton/SuperbWarfare-Boarding) — animated vehicle boarding and dismounting built on AnimCue.

---

## Supported Platforms

**[AnimCue 0.4.2](https://github.com/kltyton/AnimCue/releases/tag/v0.4.2)** adds Fabric and NeoForge builds for Minecraft 1.21.11. It fixes a one-tick delay in timeline markers and the final pose, and prevents a small step backward when a synchronized scene releases player movement.

| Minecraft | Fabric | NeoForge | Forge | Player Animation Layer |
| --- | :---: | :---: | :---: | --- |
| **26.3** | Yes | Yes | — | PAL + PAL More Rotation (optional) |
| **26.2** | Yes | Yes | — | PAL + PAL More Rotation (optional) |
| **26.1.2** | Yes | Yes | — | PAL + PAL More Rotation (optional) |
| **1.21.11** | Yes | Yes | — | PAL + PAL More Rotation (optional) |
| **1.21.1** | Yes | Yes | — | PAL + PAL More Rotation (optional) |
| **1.20.1** | Yes | — | Yes | PlayerAnimator + bendy-lib + PAL More Rotation (optional) |

---

## Core Features

- **Single-File Bedrock Extension (`interactive_animation:interactions`)**: Add a top-level `interactive_animation:interactions` block to standard GeckoLib, PAL, or Bedrock animation JSON files. Up to 64 participants per scene, keyed by the primary animation name.
- **Root & Bone Channels**: Drive whole-actor motion via `interactive_animation:root` (16 model units = 1 block, unbounded degree rotations) alongside standard per-bone `position`, `rotation`, `scale`, and `bend` channels with `linear` or `catmullrom` interpolation.
- **Ordered & Named Bindings + Bone Remapping**: Bind live `Entity`, `ItemStack`, or `BlockState` instances by role name or array order, with optional authored-to-model bone remapping (`Bindings#mapBones`).
- **Alignment, Path Checks & Controls**: Configure snap/transition alignment tolerances, optional approach path checks, world-coordinate handoff (`SceneHandle#useWorldCoordinates`), carrier following, and reference-counted AI/movement/attack/interaction leases (`AnimationControls`).
- **Camera Tracks & Modes**: Optional per-scene `camera` track plus `AUTO`, `VANILLA`, `FOLLOW`, and `LOCKED` camera modes.
- **Timeline, Sound & Particle Keyframes**: Fire server/client callbacks or auto-play registered `sound_effects` and `particle_effects` keyframes on both primary and participant tracks alongside `timeline` command markers.
- **Motion Warping, Dynamic Target Anchors, 6DoF Sockets & IK**: Dynamically adapt one authored scene to different target sizes, heights, bones, weapons, vehicles, and distances using live bone/socket/semantic anchors, multi-sync-point slope-aligned root warping (`HYBRID_APPROACH`, `SKEW_ADDITIVE`, `SCALE_ROOT_MOTION`, `DETOUR`), and multi-solver IK (`TWO_BONE`, `VIRTUAL_BEND_TWO_BONE`, `FABRIK`, `AIM`).
- **Dynamic Scene Matching, State Machine (QTE), Dynamic Props & Zero-Latency Prediction**: Auto-select best-fit scenes by sector, distance, proportions, and 3D terrain (`SceneMatcher` + `TerrainSensor`); run looping states, QTE input windows, and interrupt stacks (`SceneStateMachine`); hot-swap roles and transfer virtual socket-attached props mid-scene (`SceneProp`); resolve conflicts via `ScenePriority` and wall-avoiding `SpatialPlacementSolver`; and combine Protocol v3 C2S/S2C networking with client prediction/rollback.
- **Full MoLang Runtime & Ecosystem Bridges**: Built-in zero-dependency MoLang engine (degree-based Bedrock `math.*`, PAL `MochaMathExtensions` easings, 75+ standard `q.*` entity/world queries, `t.*`/`v.*`/`c.*`, `??`, `?:`, multi-statement `;` & `return`) usable everywhere—bone `position`/`rotation`/`scale`/`bend`, `interactive_animation:root`, `camera`, `ik.weight`, `timeline` scripts, `branches` & `state_machine` conditions, and `sound_effects`/`particle_effects` parameters (`volume`, `pitch`, `count`, `speed`, `offset`, `condition`, `pre_effect_script`)—plus zero-reflection soft bridges for GeckoLib 4/5, KBR, SBM v1/v2, and PAL (`MolangEvent` extensions) and a public `MolangRegistry` SPI.
- **Broad Zero-Hard-Dependency Render & Ecosystem Compatibility**: Works natively with vanilla models, GeckoLib 4/5, SimpleBedrockModel (`SBM` v1 & v2 + `2.6.0+` client particles), Kltyton Bedrock Runtime (`KBR` addon entities & particles), `PAL` (`1.21.1`–`26.2`), and `PlayerAnimator + bendy-lib + PAL More Rotation` (`1.20.1`), plus zero-reflection combat/frame/external-pose SPIs (`CombatBridgeRegistry`, `WorldFrameRegistry`, `ExternalPoseBridgeRegistry`) and optional soft bridges for Epic Fight, Better Combat, TaCZ, Valkyrien Skies 2, Create, and Superb Warfare.
- **Transactional Reliability, TickRate Sync & Lock-Free RenderState Snapshots (`0.4.1`)**: Atomic multi-participant transactions (`InteractiveScenes#tryPlay`), idempotent authoritative event ledger (`AuthoritativeEventLedger` + `SceneEvents`), per-viewer delta frame compression & finite-horizon server pose rewind (`ServerPoseHistory`), `/tick rate` / `/tick freeze` / `/tick step` & low-TPS clock adaptation (`TickRateClock`), late-joiner tracking sync, lock-free immutable `RenderPoseSnapshot`s (`RenderSnapshotStore`), VoxelShape/fluid-aware motion correction & mid-scene dynamic path/scene replanning (`WorldMotionCorrector`, `ScenePlanner`), bone-mask ownership & concurrent multi-scene layering (`BoneMask`, `SceneLayer`, `PoseLayerCompositor`), composite scene graphs (`SceneComposition`), live hot-reload migration (`InteractiveScenes#reload`), native `Display` entity & vanilla archetype rig driving, camera collision/occlusion avoidance & smooth post-scene recovery, plus unified `CoordinateSemantics`, `SceneId.CODEC`, `SceneDiagnostics`, and cross-version `SceneCapabilities`.

---

## Quick Start

### 1. Define a Scene in JSON

Add `interactive_animation:interactions` at the top level of your animation file:

```json
{
  "format_version": "1.8.0",
  "animations": {
    "animation.dragon.grab": {
      "animation_length": 1.2,
      "bones": {},
      "timeline": {
        "0.25": "grab",
        "0.6": "release"
      }
    }
  },
  "interactive_animation:interactions": {
    "animation.dragon.grab": {
      "participants": [
        {
          "role": "victim",
          "type": "entity",
          "id": "minecraft:player",
          "bones": {
            "interactive_animation:root": {
              "position": { "0.0": [0, 0, -16], "0.6": [0, 16, -16], "1.2": [0, 0, -80] },
              "rotation": { "0.6": [0, 0, 0], "1.2": [0, 0, 720] }
            },
            "head": {
              "rotation": { "0.25": [15, 0, 0] }
            }
          }
        }
      ]
    }
  }
}
```

### 2. Register & Play from Java

Register the packaged animation asset during mod initialization so the server loads the same file the client reads from resource packs:

```java
InteractiveScenes.register(OwnerMod.class, "example:geckolib/animations/dragon.animation.json");
```

Trigger the scene on the server:

```java
var id = new SceneId("example:geckolib/animations/dragon.animation.json", "animation.dragon.grab");
var subject = GeckoSubjects.entity(dragon, "skills", "grab", transitionTicks);
var options = PlaybackOptions.DEFAULT
        .alignment(true, true, 0.0625, result -> {
            if (!result.aligned()) playMissAnimation(result);
        })
        .markers(marker -> {
            if (marker.instruction().equals("release")) {
                marker.playback().useWorldCoordinates("victim");
            }
        });

InteractiveScenes.play(subject, id, Bindings.named(Map.of("victim", player)), options);
```

For local client-only previews, call `ClientScenes.playLocal(subject, id)`.

---

## Maven Dependency

Add the Sighs Maven repository to your `build.gradle`:

```groovy
repositories {
    maven {
        name = "Sighs Maven"
        url = uri("https://maven.sighs.cc/repository/maven-public/")
    }
}

dependencies {
    // Replace <loader>-<mc> with your target, e.g. neoforge-1.21.11, fabric-1.21.11, forge-1.20.1, fabric-26.2
    implementation "com.kltyton:interactive_animation-<loader>-<mc>:0.4.2"
}
```

---

## Examples

Standalone Blockbench scene projects (`.bbmodel`) and exported `.animation.json` files live under [`examples/`](examples/README.md) (excluded from library JAR builds). See the [Examples Wiki](docs/wiki/en/Examples.md) for walkthroughs of `duel_clash`, `door_interaction`, `universal-grab`, and `adaptive-combat-suite`, and use **[AnimCue Studio](https://github.com/kltyton/AnimCue-Studio)** (standalone Blockbench plugin repository) to author or edit scenes.

---

## Documentation (Wiki)

Full documentation is available in both English and Chinese inside [`docs/wiki/`](docs/wiki/Home.md):

| Topic | English | 简体中文 |
| --- | --- | --- |
| Wiki Home | [Home](docs/wiki/Home.md) | [首页](docs/wiki/Home_zh.md) |
| Getting Started | [Getting Started](docs/wiki/en/Getting-Started.md) | [快速开始](docs/wiki/zh/快速开始.md) |
| Animation JSON Format | [Animation Format](docs/wiki/en/Animation-Format.md) | [动画格式规范](docs/wiki/zh/动画格式规范.md) |
| Playback & Binding API | [Playback API](docs/wiki/en/Playback-API.md) | [播放与绑定 API](docs/wiki/zh/播放与绑定API.md) |
| Client Rendering & Camera | [Client Rendering & Camera](docs/wiki/en/Client-Rendering-and-Camera.md) | [客户端渲染与镜头](docs/wiki/zh/客户端渲染与镜头.md) |
| Example Projects | [Examples](docs/wiki/en/Examples.md) | [示例工程与动画参考](docs/wiki/zh/示例工程与动画参考.md) |
| Building & Architecture | [Building & Architecture](docs/wiki/en/Building-and-Architecture.md) | [构建与多版本架构](docs/wiki/zh/构建与多版本架构.md) |

---

## Building from Source

The repository uses a KltytonTemple multi-target Gradle layout (`common/src/main` for shared scene logic, `common/src/compat` for version/loader adapters, and `targets/<loader>-<mc>` for each target build).

Build any target from its subdirectory:

```bash
cd targets/neoforge-1.21.11
sh gradlew clean
sh gradlew build verifyDistribution :common:runAnimCueSelfTest
```

Pass `-PanimationCompatibility=true` when running development environments with supported PAL / PAL More Rotation dependencies.

---

## License

AnimCue is licensed under the **GNU Lesser General Public License v3.0 or later** ([LGPL-3.0-or-later](LICENSE)).
