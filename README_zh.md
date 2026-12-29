<div align="center">

<img src="docs/publishing/artwork/animcue-icon-256.png" width="128" alt="AnimCue 图标" />

# 合拍 · AnimCue

**面向 Minecraft 实体、物品与方块的共享多参与者互动动画运行库。**

[English](README.md) | [简体中文](README_zh.md) · [Wiki (EN)](docs/wiki/Home.md) | [Wiki (中文)](docs/wiki/Home_zh.md)

</div>

---

## 简介

**合拍（AnimCue）**（模组 ID：`interactive_animation`）是一个跨版本、跨加载器的 Minecraft 互动动画运行库，可通过单个 Bedrock 动画 JSON 文件，在玩家、生物、载具、物品、方块和自定义模型等多个参与者之间同步播放完整的互动演出。

创作者可以在同一时间轴上编排整体位移、骨骼变换、弯曲曲线、独立镜头与时间轴事件，再通过简洁的服务端或客户端 API 触发播放，自动完成空间对位、移动与 AI 控制权托管以及联机状态同步。

- **模组 ID**：`interactive_animation`
- **开源协议**：[LGPL-3.0-or-later](LICENSE)
- **实装演示附属**：[卓越前线：登乘演出（Superb Warfare: Boarding）](https://github.com/kltyton/SuperbWarfare-Boarding) — 基于合拍实现的卓越前线载具上下车演出模组。

---

## 支持版本与加载器

**[合拍 0.4.2](https://github.com/kltyton/AnimCue/releases/tag/v0.4.2)** 新增 Minecraft 1.21.11 的 Fabric 和 NeoForge 版本，修复了时间轴标记和末帧姿态可能晚一刻触发的问题，也修复了联机场景结束、玩家恢复移动时偶尔出现的轻微回退。

| Minecraft 版本 | Fabric | NeoForge | Forge | 玩家动画层 |
| --- | :---: | :---: | :---: | --- |
| **26.3** | 支持 | 支持 | — | PAL + PAL More Rotation（可选） |
| **26.2** | 支持 | 支持 | — | PAL + PAL More Rotation（可选） |
| **26.1.2** | 支持 | 支持 | — | PAL + PAL More Rotation（可选） |
| **1.21.11** | 支持 | 支持 | — | PAL + PAL More Rotation（可选） |
| **1.21.1** | 支持 | 支持 | — | PAL + PAL More Rotation（可选） |
| **1.20.1** | 支持 | — | 支持 | PlayerAnimator + bendy-lib + PAL More Rotation（可选） |

---

## 核心特性

- **单文件 Bedrock 扩展（`interactive_animation:interactions`）**：直接写入现有 GeckoLib、PAL 或 Bedrock 动画 JSON 顶层，以主动画名关联最多 64 个参与者。
- **整体与关节轨道**：使用 `interactive_animation:root` 驱动整体位移与旋转（16 模型单位 = 1 格，旋转角度支持超过 360°），普通骨骼支持 `position`、`rotation`、`scale`、`bend` 四类通道及 `linear` / `catmullrom` 插值。
- **按名 / 按序绑定与骨骼映射**：可将世界中的 `Entity`、`ItemStack` 或 `BlockState` 按角色名或数组顺序绑定到参与者，并支持「动画骨骼名 → 实际模型骨骼名」重映射（`Bindings#mapBones`）。
- **对位、路径检查与控制权托管**：支持无过渡直对位、对位容差回调、路径可达性检查、世界坐标脱手（`SceneHandle#useWorldCoordinates`）、载体跟随以及引用计数式的 AI / 移动 / 攻击 / 交互控制权锁（`AnimationControls`）。
- **独立镜头轨道与模式**：支持与 `participants` 同级的 `camera` 轨道，提供 `AUTO`、`VANILLA`、`FOLLOW`、`LOCKED` 四种镜头模式。
- **时间轴、声音与粒子关键帧**：除主动画 `timeline` 指令事件外，还支持主体与参与者轨道上的 `sound_effects` 与 `particle_effects` 关键帧（支持自定义回调拦截与自动播放）。
- **Motion Warping、动态目标锚点、6DoF 挂点与 IK 逆向运动学**：基于实时骨骼/6DoF 挂点（武器、载具、方块）与语义体型回退锚点、多同步点坡度对齐根运动修正（`HYBRID_APPROACH` / `SKEW_ADDITIVE` / `SCALE_ROOT_MOTION` / `DETOUR` 局部绕障）以及多求解器 IK（`TWO_BONE` / `VIRTUAL_BEND_TWO_BONE` / `FABRIK` / `AIM`），让同一套互动动画自动适配任意体型、身高、武器与载具。
- **动态场景匹配、完整状态机（QTE）、动态道具与零延迟预测回滚**：按相对方位、距离、体型与三维地形（台阶/靠墙/悬崖/净空）自动匹配最优场景（`SceneMatcher` + `TerrainSensor`）；支持循环态、QTE 按键/连点/长按窗口与打断压栈恢复（`SceneStateMachine`）；支持运行中角色热替换与虚拟道具跨角色平滑交接（`SceneProp`）、跨场景优先级抢占（`ScenePriority`）、智能避墙对齐（`SpatialPlacementSolver`）以及 Protocol v3 双向网络与客户端零延迟预起播/回滚。
- **完整 MoLang 引擎与四大生态桥接**：内置零依赖 MoLang 引擎（角度制 Bedrock `math.*`、PAL `MochaMathExtensions` 缓动、75+ 标准 `q.*` 实体/世界查询、`t.*`/`v.*`/`c.*`、`??`/`?:`、分号多语句与 `return`），全面支持骨骼 `position`/`rotation`/`scale`/`bend`、`interactive_animation:root`、`camera`、`ik.weight`、`timeline` 脚本、`branches`/`state_machine` 条件以及 `sound_effects`/`particle_effects` 参数（`volume`/`pitch`/`count`/`speed`/`offset`/`condition`/`pre_effect_script`）；并提供 GeckoLib 4/5、KBR、SBM v1/v2、PAL（含 `MolangEvent` 扩展）四套零反射软兼容桥与公开 `MolangRegistry` 扩展 SPI。
- **零硬依赖多系统渲染与生态兼容**：自动适配原版实体与皮肤外层、GeckoLib 4/5、SimpleBedrockModel（`SBM` v1 & v2 与 `2.6.0+` 客户端粒子）、Kltyton Bedrock Runtime（`KBR`）、`PAL`（`1.21.1`–`26.2`）以及 `1.20.1` 的 `PlayerAnimator + bendy-lib + PAL More Rotation`，并提供零反射战斗/移动参考系/跨库最终姿态 SPI（`CombatBridgeRegistry` / `WorldFrameRegistry` / `ExternalPoseBridgeRegistry`）与 Epic Fight、Better Combat、TaCZ、Valkyrien Skies 2、Create、Superb Warfare 可选软兼容。
- **事务可靠性、TickRate 同步与无锁渲染快照（`0.4.1`）**：支持原子化多参与者场景事务（`InteractiveScenes#tryPlay`）、幂等权威事件账本（`AuthoritativeEventLedger` + `SceneEvents`）、按观察者增量帧抑制与有限时间回溯（`ServerPoseHistory`）、`/tick rate` / `/tick freeze` / `/tick step` 与低 TPS 适配（`TickRateClock`）、实体追踪晚加入全量恢复、无锁不可变 `RenderPoseSnapshot` 抽取绘制分离（`RenderSnapshotStore`）、VoxelShape/流体感知运动修正与动态路径/场景重规划（`WorldMotionCorrector`、`ScenePlanner`）、骨骼级控制权与多场景分层叠加（`BoneMask`、`SceneLayer`、`PoseLayerCompositor`）、顺序/并行/嵌套场景组合（`SceneComposition`）、资源热重载安全迁移（`InteractiveScenes#reload`）、原版 `Display` 实体与多骨架别名适配、镜头防穿墙与平滑视角恢复，以及统一的 `CoordinateSemantics`、`SceneId.CODEC`、`SceneDiagnostics` 与跨版本 `SceneCapabilities`。

---

## 快速开始

### 1. 编写互动动画 JSON

在标准动画 JSON 顶层添加 `interactive_animation:interactions`：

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

### 2. 注册并触发播放

在模组初始化时注册服务端资源，客户端会自动从资源包读取同一路径的动画文件：

```java
InteractiveScenes.register(OwnerMod.class, "example:geckolib/animations/dragon.animation.json");
```

在服务端触发互动场景：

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

若仅需在客户端本地预览缺省素材或本地绑定实例，可使用 `ClientScenes.playLocal(subject, id)`。

---

## Maven 依赖接入

在 `build.gradle` 中添加 Sighs Maven 仓库与对应目标坐标：

```groovy
repositories {
    maven {
        name = "Sighs Maven"
        url = uri("https://maven.sighs.cc/repository/maven-public/")
    }
}

dependencies {
    // 将 <loader>-<mc> 替换为实际目标，例如 neoforge-1.21.11、fabric-1.21.11、forge-1.20.1、fabric-26.2
    implementation "com.kltyton:interactive_animation-<loader>-<mc>:0.4.2"
}
```

---

## 示例工程

仓库根目录的 [`examples/`](examples/README.md) 提供了独立的美术示例工程（`.bbmodel`）与导出的 `.animation.json`（不打包进库本体的发行 `.jar`），涵盖 `duel_clash`、`door_interaction`、`universal-grab` 与 `adaptive-combat-suite`。使用说明请参阅 [示例工程与动画参考](docs/wiki/zh/示例工程与动画参考.md)；Blockbench 场景编辑请前往独立插件仓库 **[AnimCue Studio](https://github.com/kltyton/AnimCue-Studio)**。

---

## 完整文档（Wiki）

完整中英文开发手册位于 [`docs/wiki/`](docs/wiki/Home_zh.md)：

| 主题 | 简体中文 | English |
| --- | --- | --- |
| Wiki 首页 | [首页](docs/wiki/Home_zh.md) | [Home](docs/wiki/Home.md) |
| 快速开始 | [快速开始](docs/wiki/zh/快速开始.md) | [Getting Started](docs/wiki/en/Getting-Started.md) |
| 动画格式规范 | [动画格式规范](docs/wiki/zh/动画格式规范.md) | [Animation Format](docs/wiki/en/Animation-Format.md) |
| 播放与绑定 API | [播放与绑定 API](docs/wiki/zh/播放与绑定API.md) | [Playback API](docs/wiki/en/Playback-API.md) |
| 客户端渲染与镜头 | [客户端渲染与镜头](docs/wiki/zh/客户端渲染与镜头.md) | [Client Rendering & Camera](docs/wiki/en/Client-Rendering-and-Camera.md) |
| 示例工程参考 | [示例工程与动画参考](docs/wiki/zh/示例工程与动画参考.md) | [Examples](docs/wiki/en/Examples.md) |
| 构建与多版本架构 | [构建与多版本架构](docs/wiki/zh/构建与多版本架构.md) | [Building & Architecture](docs/wiki/en/Building-and-Architecture.md) |

---

## 从源码构建

工程按 KltytonTemple 多目标结构组织：共享场景逻辑位于 `common/src/main`，版本与加载器差异位于 `common/src/compat`，各目标构建位于 `targets/<loader>-<mc>`。

进入对应目标目录执行 Gradle Wrapper：

```bash
cd targets/neoforge-1.21.11
sh gradlew clean
sh gradlew build verifyDistribution :common:runAnimCueSelfTest
```

在支持 PAL 的目标上调试兼容环境时，可附加 `-PanimationCompatibility=true`。

---

## 开源协议

本项目基于 **GNU Lesser General Public License v3.0 or later**（[LGPL-3.0-or-later](LICENSE)）发布。
