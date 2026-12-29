# 播放与绑定 API

[Wiki 首页](../Home_zh.md) | [English](../en/Playback-API.md)

合拍的公共服务端/通用 API 位于 `com.kltyton.interactiveanimation.api`，GeckoLib 便捷入口位于 `com.kltyton.interactiveanimation.compat.geckolib`。

---

## `InteractiveScenes`

负责注册服务端资源文件并启动联机同步场景：

```java
InteractiveScenes.register(Class<?> resourceOwner, String animationFile);

SceneHandle InteractiveScenes.play(SceneSubject subject, SceneId scene, Object... participants);
SceneHandle InteractiveScenes.play(SceneSubject subject, SceneId scene, Bindings bindings, PlaybackOptions options);
```

- `animationFile` 必须是以 `.json` 结尾的完整资源路径，例如 `"mymod:animations/duel.animation.json"`。
- 客户端在资源重载时会自动读取同一资源路径。

---

## `SceneId`

通过完整文件路径与动画名唯一确定一条互动场景：

```java
var id = new SceneId("mymod:animations/duel.animation.json", "animation.duel.clash");
```

---

## `SceneSubject` 与 `GeckoSubjects`

`SceneSubject` 描述主动画的拥有者，提供每帧空间基准 `Frame(position, yaw)`、存活校验、关联实体及主控制器回调（`play` / `stop` / `transitionTicks`）。

### 内置工厂方法

```java
SceneSubject.entity(Entity entity)
SceneSubject.block(BlockEntity block, float yaw)
SceneSubject.item(ItemStack stack, Entity holder)
```

对接自定义主控制器时使用 `playback(...)`：

```java
SceneSubject subject = SceneSubject.entity(boss)
        .playback(transitionTicks, () -> startNativeAnim(), () -> stopNativeAnim());
```

对于需要自定义运动轨迹的场景（如脚本化的载具登乘路径），可直接构造 `new SceneSubject(level, frameSupplier, validSupplier, entity, transitionTicks, nativePlayback, play, stop)`。

### 共用固定锚点的双玩家场景

`SceneSubject.entity(a)` 会随 A 移动。只把 A 设为锚点不会锁住 A。若两人都应由场景控制，在服务端保存一次坐标和朝向，再将两名玩家绑定为参与者。下例假定 `id` 已注册，`a` 和 `b` 是同一维度内的玩家。

```java
var level = a.level();
var frame = SceneSubject.Frame.of(a);
var subject = new SceneSubject(level, () -> frame,
        () -> a.isAlive() && b.isAlive() && a.level() == level && b.level() == level,
        null, 0, false, () -> {}, () -> {});
var handle = InteractiveScenes.play(subject, id,
        Bindings.named(java.util.Map.of("a", a, "b", b)),
        PlaybackOptions.DEFAULT.controls(true, false, false, false));
```

为两个角色都编写 `interactive_animation:root`，并让图层掩码允许根运动。A 可用固定的 `"position": [0, 0, 0]`，B 的轨迹相对于同一个锚点。首个控制参数锁定被驱动角色的移动输入，实体碰撞规则保持不变。

### GeckoLib 便捷入口（`GeckoSubjects`）

```java
// 实体（GeckoLib 4 与 5 通用）
GeckoSubjects.entity(geoEntity, "controllerName", "triggerName", serverTransitionTicks);

// 实体直接传入控制器获取过渡 tick（GeckoLib 5）
GeckoSubjects.entity(geoEntity, controller, "triggerName");

// 方块实体与物品
GeckoSubjects.block(geoBlockEntity, yaw, "controllerName", "triggerName", transitionTicks);
GeckoSubjects.item(stack, holder, instanceId, "controllerName", "triggerName", transitionTicks);
```

---

## `Bindings`

将运行时的 `Entity`、`ItemStack` 或 `BlockState` 绑定到参与者角色，并支持按角色配置骨骼重映射：

```java
Bindings.defaults()                          // 仅使用 JSON 中的缺省预览素材
Bindings.ordered(entityA, entityB)           // 按 participants 数组顺序依次绑定
Bindings.named(Map.of("rider", player))      // 按角色名精确绑定
```

### 骨骼映射

无需修改动画文件即可将动画中的骨骼名映射到目标模型的实际骨骼名：

```java
var bindings = Bindings.named(Map.of("hero", player))
        .mapBones("hero", Map.of("torso", "body"));
```

映射方向为：**动画骨骼名 → 实际模型骨骼名**。

---

## `PlaybackOptions`

基于 `PlaybackOptions.DEFAULT` 链式构造的不可变播放配置：

| 配置方法 | 默认值 | 说明 |
| --- | --- | --- |
| `alignment(snap, checkPath, tolerance, handler)` | `snap=true`, `checkPath=false`, `tolerance=0.0625` | 控制无过渡直对位、接近路径检查、对位容差（单位：格）及对位结果回调 `Consumer<AlignmentResult>`。 |
| `controls(lockDriven, subjectAi, attack, interaction)` | `lockDriven=true`，其余 `false` | 控制是否锁定受驱动参与者的移动/AI，以及是否暂停主体 AI、攻击与交互输入。 |
| `camera(CameraMode)` | `CameraMode.AUTO` | 可选 `AUTO`、`VANILLA`、`FOLLOW`、`LOCKED`。 |
| `carrier(Entity)` | `null` | 指定可选的运动载体实体。 |
| `markers(Consumer<Marker>)` | 空回调 | 接收主动画 `timeline` 触发的 `Marker(playback, instruction, seconds)` 事件。 |
| `sounds(Consumer<SoundKeyframe>)` | 自动播放（非原生主轨／参与者轨） | 拦截 `sound_effects` 触发的 `SoundKeyframe(playback, role, effect, locator, seconds, position)`（传入 `ignored -> {}` 可禁用自动播放）。 |
| `particles(Consumer<ParticleKeyframe>)` | 自动播放（非原生主轨／参与者轨） | 拦截 `particle_effects` 触发的 `ParticleKeyframe(playback, role, effect, locator, script, seconds, position)`。 |

### `SceneEffects`

可在自定义 `.sounds(...)` / `.particles(...)` 回调中复用合拍内置的注册表声音播放与粒子生成逻辑：

```java
SceneEffects.playSound(level, soundKeyframe);
SceneEffects.playSound(level, sourceEntity, position, "minecraft:block.anvil.land", 1.0F, 1.0F);
SceneEffects.spawnParticle(level, particleKeyframe);
SceneEffects.spawnParticle(level, position, "minecraft:crit");
SceneEffects.spawnParticle(level, position, "mymod:custom_kbr_fx", "v.size=0.75;");
SceneEffects.spawnParticle(level, sourceEntity, position, "mymod:custom_kbr_fx", "v.size=0.75;");
```

未注册/非法 ID 以及无法直接作为 `ParticleOptions` 实例化的参数化粒子会安全返回 `false` 而不抛异常；当 `keyframe.playback()` 为 `null` 时，`playSound(level, keyframe)` 会跳过实体绑定查找并使用 `SoundSource.NEUTRAL` 在 `keyframe.position()` 处播放。

当运行环境同时安装了 **Kltyton Bedrock Runtime**（`kltyton_bedrock_runtime`，兼容 Lite 与完整版）时，`SceneEffects.spawnParticle`（以及参与者轨与非原生 `nativePlayback = false` 主轨的默认粒子关键帧路径）在原版 `PARTICLE_TYPE` 未命中时会自动软兼容回退至 KBR `particle_definitions/*.json` 的暴雪 Billboard 与 3D 模型粒子，并自动传入可选的 `script` MoLang 初始化表达式；若客户端共装 **SimpleBedrockModel `2.6.0+`** 且原版与 KBR 均未命中，还会进一步安全回退到 SBM 的客户端本地粒子发射器（`ParticleDefinitionLoader` / `WorldEmitterManager`）；未安装 KBR/SBM 时零依赖、零报错，未知或参数化粒子 ID 仍安全返回 `false`。

若下游自定义渲染管线（例如延迟提交队列）使用 **SimpleBedrockModel（`v1` / `v2`）**，可直接调用类加载安全入口 `SbmScenes.available()` 与 `SbmScenes.apply(ClientActor, Object)` 一步完成骨骼叠加与绘制后还原。

### `AlignmentResult`

```java
record AlignmentResult(String role, Status status, Vec3 initial, Vec3 target, Vec3 reached)
```

`Status` 枚举包括：`ALIGNED`、`MISALIGNED`、`BLOCKED`、`CANCELLED`。提供 `aligned()`、`initialOffset()`、`remainingOffset()` 辅助方法。

---

## `SceneHandle`

由 `InteractiveScenes.play(...)` 与 `ClientScenes.playLocal(...)` 返回的播放句柄：

- `State state()` — 返回 `APPROACHING`、`PLAYING`、`FINISHED` 或 `CANCELLED`。
- `Map<String, AlignmentResult> alignmentResults()` — 查询各角色对位结果。
- `Object binding(String role)` — 获取角色当前绑定的运行时实例。
- `void cancel()` — 立即终止场景并释放全部控制权租约。
- `void useWorldCoordinates(String role)` — 将指定参与者从主锚点局部坐标切换为世界坐标（适合在 `timeline` 标记中触发投掷/脱手）。
- `void follow(String role, Entity carrier)` — 切换指定参与者跟随特定载体实体。
- `SceneId sceneId()` — 获取当前正在播放的场景 ID（分支切换后会实时更新）。
- `void setWarpTarget(String anchorId, MotionWarp.Target target)` — 运行时动态更新 Motion Warping 目标位姿。
- `void setAnchorProvider(String anchorId, TargetAnchor.Provider provider)` — 运行时动态注入自定义目标锚点解析器。
- `void branchTo(SceneId target, SceneBranch.Transition transition)` — 在保持当前会话 UUID 与控制权租约的前提下无缝分支切换并跨淡过渡到目标场景。
- `void detachRole(String role)` — 将指定非关键参与者单独脱手并释放其控制权，其余参与者继续演出。
- `void setPlaybackRate(double rate)` / `double playbackRate()` / `double effectivePlaybackRate()` / `void setTimeScaleProvider(ToDoubleFunction<SceneHandle>)` — 运行期动态更新或绑定单场景局部时间缩放（`0.0` = 顿帧暂停、`1.0` = 原速、`(0, 1)` = 慢放、`> 1` = 加速），严格保持相位、跨分支混合、关键帧幂等、控制租约与其他场景原速，并在 `branchTo` 后自动延续（`0.4.1+hotfix4`）。

### 高级播放选项（`PlaybackOptions` 链式配置）

| 配置方法 | 说明 |
| --- | --- |
| `recovery(SceneRecovery.Policy[, Consumer<SceneRecovery.Event>])` | 配置死亡、掉线、区块卸载、外部传送、跨维度与客户端超时看门狗恢复策略（含安全非窒息位置回退、可选角色脱手与事件回调）。 |
| `blend(SceneBlend.Config)` | 配置或覆盖 JSON 的入场混合、片尾淡出或非阻塞后置淡出（`POST_RELEASE`）时长与缓动曲线。 |
| `anchor(String id, TargetAnchor.Provider)` / `warpTarget(String id, MotionWarp.Target)` | 为 Motion Warping 与 IK 绑定动态目标锚点或坐标。 |
| `warp(String role, MotionWarp.Window)` | 以代码方式为指定角色追加 Motion Warping 窗口。 |
| `ik(String role, IkConstraint.Spec)` | 以代码方式为指定角色追加 Two-Bone / Aim / FABRIK 逆向运动学约束。 |
| `branchCondition(String key, Predicate<SceneBranch.Context>)` / `onBranch(...)` / `branchSubject(...)` | 注册声明式分支条件、分支回调与主控制器联动切换器。 |
| `latencyCompensation(double scale)` | 调整多人联机网络延迟补偿比例（默认 `1.0`，允许 `[0.0, 1.5]`）。 |
| `layer(SceneLayer.Config)` | 配置骨骼级控制权遮罩（`BoneMask`）与多场景联机分层叠加模式（`OVERRIDE` / `MASKED_BLEND` / `ADDITIVE`）（`0.4.1+`）。 |
| `worldMotion(WorldMotionCorrector.Policy)` | 开启 VoxelShape 连续台阶/半砖抬升、低顶净空限制、岩浆避险、水中浮力、悬崖防跌落与旁观实体推开（`0.4.1+`）。 |
| `clockMode(TickRateClock.Mode)` | 选择 `GAME_TICK`、`TICK_RATE_AWARE`（适配 `/tick rate`、`/tick freeze`、`/tick step`）或 `LOW_TPS_COMPENSATED` 时钟模式（`0.4.1+`）。 |
| `playbackRate(double)` / `timeScale(ToDoubleFunction<SceneHandle>)` | 配置场景初始局部速率或每 tick 动态时间缩放提供者（与宿主世界时钟乘法复合，`branchTo` 后自动保留；可配合 `TimeScaleRegistry.forRole(...)` / `forAllParticipants()` 零耦合跟随实体慢放与顿帧）（`0.4.1+hotfix4`）。 |
| `planner(ScenePlanner.Plan)` | 开启运行中动态避障绕行与候选场景自动重规划（`0.4.1+`）。 |

### `0.4.1` 事务可靠性、组合与生态协作 API

- **原子事务与权威事件**：`InteractiveScenes.tryPlay(...)` 返回 `SceneTransaction.Receipt`（失败零租赁泄漏回滚）；`SceneEvents.subscribe(...)` 订阅有序生命周期与幂等关键帧事件（`AuthoritativeEventLedger`）。
- **历史回溯与动态参与者**：`SceneHandle.sampleRewoundPose(role, rewindSeconds)` 进行有限时间窗口回溯；`SceneHandle.addParticipant(role, binding)` 支持运行中动态加入/恢复参与者。
- **场景组合与热重载迁移**：`InteractiveScenes.playComposite(...)` 执行 `SceneComposition` 顺序/并行/嵌套组合；`InteractiveScenes.reload(owner, file)` 在线迁移兼容运行中场景。
- **无锁渲染快照、诊断与跨版本 Capability**：`ClientScenes.snapshot(entityId)` 无锁读取已合成的不可变 `RenderPoseSnapshot`；`InteractiveScenes.diagnostics()` 返回性能指标；`SceneCapabilities` 与 `ExternalPoseBridgeRegistry` 提供零反射跨库 SPI。
- **处决死亡受方视觉姿态保留（`0.4.1+hotfix3`）**：`SceneRecovery.Action.HOLD_VISUAL_POSE` 与 `SceneRecovery.Policy.holdVisualPoseOnDeath(role, releaseMarkers...)` 在保留服务端真实伤害、死亡、经验与掉落的同时，让客户端继续显示受方最后一段收势姿态（抑制原版 90° 死亡倾倒并在实体被移除后无缝续播缓存外观），直至命中指定 ragdoll 标记、调用 `SceneHandle.detachRole(role)` 或场景结束。
- **单场景局部时间缩放与跨模组 `TimeScaleRegistry`（`0.4.1+hotfix4`）**：将单场景/参战者局部时钟与宿主世界 `TickRateManager` 正交解耦，支持命令式 `SceneHandle.setPlaybackRate(double)`（及 `SceneComposition.Handle.setPlaybackRate(double)`）、声明式 `PlaybackOptions.playbackRate(double)` / `timeScale(ToDoubleFunction<SceneHandle>)` 与零反射实体时间膨胀 SPI `TimeScaleRegistry`（内置 `forRole`、`forRoles`、`forEntity`、`forAllParticipants` 及 `SceneCapabilities.TIME_SCALE`），同步修复客户端分支混合计时、本地场景单调时钟与 PLL 速率骤降防回跳。
- **高帧率平滑渲染插值与受驱实体同步（`0.4.1+hotfix5`）**：将远端客户端时间补偿升级为 C0 连续的 `[prevRenderedSeconds, renderedSeconds]` 区间插值并适配 `DeltaFrameCodec` 静止帧抑制与 20 Hz 线程相位抖动，消除双人配对处决及远端演出的 20 Hz 卡顿与外推锯齿；为 `PoseHistoryBuffer` 补齐 ±180° 最短弧根偏航插值；在客户端统一维护全部受驱角色（含本地玩家与受方实体）的 `xo/yo/zo -> setPos` 与最短弧展开偏航，确保角色渲染、原版实体位置及镜头完全锁相。

---

## `AnimationControls`

挂载在实体实例上的引用计数式控制权托管（涵盖 `ai`、`movement`、`attacks`、`interaction`）。多个重叠场景的控制项会自动合并，直到最后一个租约释放才恢复实体原状态。

带有自定义 AI 或状态机的实体模组可通过 `AnimationControls.register` 注册适配策略：

```java
AnimationControls.register(MyModEntities.CUSTOM_BOSS.get(), (entity, controls) -> {
    var boss = (CustomBossEntity) entity;
    if (controls.ai()) boss.setScriptPaused(true);
    return () -> {
        if (controls.ai()) boss.setScriptPaused(false);
    };
});
```

---

## 高级运行时与生态扩展 API

- **动态场景匹配（`SceneMatcher` / `InteractiveScenes.playMatched`）**：从候选场景列表（或通过 `SceneMatcher.fromRegisteredAssets(...)` 读取 JSON `match` 块）中按方位、距离、体型与三维地形特征自动评分并起播最优场景。
- **优先级抢占与空间避障（`PlaybackOptions`）**：通过 `.priority(ScenePriority.Config.preemptLower(ScenePriority.FINISHER))` 支持高优先级场景安全抢占冲突场景；通过 `.smartRelocate(SpatialPlacementSolver.Options.DEFAULT)` 在靠墙时自动旋转/平移整套场景寻找可用净空；通过 `.groundSnap(true)` 启用三维台阶/半砖贴地。
- **客户端零延迟预测与回滚**：客户端调用 `ClientScenes.predictLocal(...)` 零延迟起播并获取 `predictionId`，服务端在 `PlaybackOptions.prediction(predictionId)` 中传入以无缝晋升，或调用 `InteractiveScenes.rejectPrediction(player, predictionId)` 触发客户端平滑回滚。
- **状态机与动态道具/角色热插拔（`SceneHandle`）**：提供 `replaceRole`、`spawnProp`、`transferProp`、`releaseProp`、`pushInterruptState` 与 `currentStateName`；客户端通过 `ClientScenes.reportInput(key, action)` 上报 QTE 按键。
- **通用 Socket 与生态 SPI**：通过 `SocketRegistry` 注册实体/物品/方块 6DoF 挂点；通过 `CombatBridgeRegistry` 与 `WorldFrameRegistry` 接入战斗 Mod 与移动参考系（内置 Epic Fight、Better Combat、TaCZ、Valkyrien Skies 2、Create 与 Superb Warfare 的零反射可选软兼容）。
