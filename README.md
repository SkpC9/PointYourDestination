# Point Your Destination!

用望远镜看向远处，把眼前的风景变成 Xaero's Minimap 上可以前往的航点。

本模组受《塞尔达传说：旷野之息》的望远镜标点启发：手持原版望远镜观察，瞄准目标并按下标点键，即可在视线落点创建航点。除已加载的原版地形外，还支持通过可选的 Voxy 或 Distant Horizons 查询远距离 LOD。

当前版本：**1.2.4**，面向 **Minecraft 1.21.1 / NeoForge**。

## 功能

- 望远镜准星标点，默认使用鼠标左键。
- 已加载地形使用原版方块射线。
- 可选 **Voxy** 远距离 LOD 查询：不需要安装 Distant Horizons；同时兼容官方 Voxy（0.2.x 线）与第三方 Neo-Voxy 移植（0.5.x 线，原生 NeoForge）。
- 可选 **Distant Horizons** 远距离查询，作为 Voxy 之外的兼容路径。
- 两者都不安装时仍可正常使用原版近处标点。
- 可标记/取消标记已加载的存活生物，并显示发光和准星反馈。
- 望远镜滚轮缩放与中键自动缩放。
- 与其他模组的 FOV 缩放共存：不使用本模组望远镜时不覆盖其瞄准/开镜视野。
- 与迅捷、疾跑、创造模式飞行等玩家 FOV 变化平滑衔接：开镜和关镜恢复都跟随当前有效 FOV，不再在恢复末尾跳变。
- 游戏内配置自动创建的航点为“目的地”或“临时”类型。
- Just Zoom 共存适配：使用本模组望远镜时忽略 Just Zoom，退出后按需交还。
- 完整的中英文配置界面翻译。

## 前置与兼容性

| 组件 | 是否必需 | 说明 |
|---|---|---|
| Minecraft 1.21.1 + NeoForge | 必需 | 客户端模组 |
| Xaero's Minimap | 必需 | 已测试 26.6.0；航点写入当前世界/维度 |
| Voxy | 可选 | 已测试两条线：官方 Fabric 0.2.16-beta（经 Roxy 0.4.2.1 加载）与第三方 Neo-Voxy 0.5.1-beta.1（原生 NeoForge，需 Sodium 0.8.12–0.9.x）。二者 modId 均为 `voxy`，同一整合包只能安装其一 |
| Distant Horizons | 可选 | 保留兼容路径；没有安装不影响启动 |
| Just Zoom | 可选 | 已针对 2.1.0 适配；不安装也可正常使用 |

Voxy、Roxy、Distant Horizons、Just Zoom、Xaero's Minimap 都是独立模组，**未打包在本模组 JAR 中**。本模组通过反射接入 Voxy，兼容保留 `me.cortex.voxy` 公共接口的构建（官方 0.2.x 线与 Neo-Voxy/NHblock714 移植线均已实机验证）；其他 Voxy/Roxy 或 Just Zoom 版本可能改变接口，兼容性需单独验证。

## 安装

1. 为 Minecraft 1.21.1 安装 NeoForge 和 Xaero's Minimap。
2. 将 `point_your_destination-1.2.4.jar` 放入整合包的 `mods` 目录。
3. 如需远距离标点，安装 Voxy（及其 Roxy 桥接）或 Distant Horizons。
4. 重启游戏。可在 `Mods → Point Your Destination → Config` 中调整设置。

## 使用方法

### 望远镜标点

1. 手持原版望远镜，按住**鼠标右键**进入观察；此时可以用**滚轮**调整缩放倍率。
2. 移动准星对准目标。已加载的近处方块直接由原版射线命中；远处 LOD 地形会查询已缓存的 Voxy / Distant Horizons 数据。
3. 按**标点键**创建航点。默认是**鼠标左键**，可在游戏控制设置的“目之所及”分类里改键。
4. 新的航点会出现在 Xaero's Minimap 的当前航点集合中，默认名称是“目的地 N”。

提示：

- 按**鼠标中键**默认触发自动缩放；鼠标中键也可在控制设置中更改。
- 准星指向存活生物时按标点键，可以切换其发光标记；该行为可在配置里关闭。
- 瞄准天空或没有可标记地形时会显示“无效的标记地点”。
- 游戏内关闭滚轮缩放后，本模组不再修改望远镜的 FOV、灵敏度或滚轮。

### 自动航点类型

打开 `Mods → Point Your Destination → Config`，进入 **自动航点类型（Automatic Waypoint Type）**：

- **目的地（Destination，默认）**：Xaero 的普通目的地航点，创建后立即保存；退出并重进世界仍保留。
- **临时（Temporary）**：Xaero 的临时航点，只在当前游戏会话存在，不写入航点文件；重进世界会清空，适合方便清理的临时目标。

切换后只影响新创建的航点。两种类型都保留“目的地 N”的命名、星形图标和全局可见性。

### Voxy 与 Distant Horizons 的命中规则

- 同时存在可用后端时优先尝试 Voxy；Voxy 不可用时可回退 Distant Horizons。
- Voxy 0 级命中是 1 格粒度的方块位置；更高等级是粗体素近似位置，可能受 LOD 分辨率和缓存覆盖影响。
- LOD 只描述地形体素，不保存单独的生物、掉落物或方块实体。当前版本按“非空气体素”判定，因此水面、树叶、草和透明方块也可能被命中。
- 粗层 LOD 尚未写入而细层已写入时（例如刚切换 Voxy 实现、新世界或清过 Voxy 缓存），查询会自动下探到已有数据的更细层，不会因此漏标；沿射线所有层都无数据时才报“无效的标记地点”。
- Distant Horizons 的远距离射线仍可能较慢；Voxy 查询走本地 LOD 快照，实际耗时取决于已加载数据、磁盘/缓存状态与硬件。

### Just Zoom 共存

当 Just Zoom 2.1.0 已安装且本模组滚轮缩放开启时：

- 使用望远镜观察期间，按下或按住 **Just Zoom 键**会被完全忽略，直到松开右键退出望远镜；Just Zoom 不会改变 FOV、灵敏度或滚轮。
- 松开右键时，如果 Just Zoom 键仍实际按住，会立即由 Just Zoom 接管，无需重按；如果已松开，它保持未激活。
- 不拿望远镜时 Just Zoom 照常工作。绑键跟随 Just Zoom 自己的按键设置，不固定为某个键；判断依据是正在使用望远镜，不固定为右键硬件事件。
- 该适配针对 Just Zoom 2.1.0；未安装或版本接口不同不会阻止游戏启动。

## 配置项

配置入口：`Mods → Point Your Destination → Config`。修改新航点类型无需重启即对新标点生效。

| 配置项 | 默认 | 说明 |
|---|---|---|
| 自动航点类型 `waypointType` | 目的地 | 目的地或临时航点 |
| 标点音量 `soundVolume` | 0.5 | 航点音效音量，0.0～1.0 |
| 准星动画 `animationEnabled` | 开 | 放置航点时播放准星动画 |
| 滚轮缩放 `scrollZoomEnabled` | 开 | 使用望远镜时允许滚轮调整倍率 |
| 最小缩放倍率 `scrollZoomMin` | 1.0 | 至少 1.0 |
| 最大缩放倍率 `scrollZoomMax` | 40.0 | 最高 64.0，且不小于最小值 |
| 标记生物 `entityMarkEnabled` | 开 | 可用望远镜标记/取消标记生物并发光 |

## 常见问题

**为什么远处没有创建航点？**
确认目标在已加载或 Voxy/DH 已缓存的地形上；刚进入世界或 LOD 尚未写入时可能查询不到。1.2.4 起，粗层 LOD 缺失但细层已写入的情况会自动下探更细层命中，不再漏标；沿射线所有层都无数据时仍会判空。正式版不会为正常标点输出逐次诊断；只有初始化、查询或保存异常时才会在日志留下 `WARN`/`ERROR`。

**为什么临时航点重启后不见了？**
这是 Xaero 临时类型的原生行为。需要跨存档保留请选择“目的地”。

**为什么使用 Just Zoom 时本模组接管了缩放？**
手持望远镜期间本模组优先；松开右键后若仍按住 Just Zoom 键会立即交还。若不希望这样，可在配置中关闭本模组滚轮缩放。

**有实时测距/坐标 HUD 吗？**
1.2.x 不包含。Voxy 射线虽快，但持续 HUD 需要不断查询并复制 LOD 快照，会增加常态 CPU 与内存分配开销，因此本版未实装。

**会影响其他模组的右键瞄准、枪械开镜或缩放吗？**
不会。本模组只在使用原版望远镜期间及自己的关镜收尾阶段管理 FOV；没拿望远镜时不会把其他模组降低的 FOV 强制改回常态，也不会拦截它们的滚轮或鼠标灵敏度。

**为什么喝迅捷药水或创造模式飞行时关闭望远镜不再跳变？**
原版 FOV 会乘以玩家当前的 FOV 修饰符。1.2.3 起，开镜、关镜恢复和中键自动缩放都以这个“当前有效 FOV”为基准，并像原版一样平滑跟随修饰符变化，因此恢复结束交还原版时不会从配置 FOV 突然跳到迅捷/飞行后的 FOV。

## 从源码构建与测试

需要 Java 21。构建由 NeoForge ModDevGradle 配置：

```bash
./gradlew build
```

`build` 会执行 `voxyTraversalSelfTest`（与 Minecraft 无关的 Voxy 分层射线算法合成测试）和 `fovRecoverySelfTest`（望远镜关镜 FOV 恢复曲线的合成测试）。游戏内测试需要按上面的前置配置安装客户端和依赖。

## 许可与致谢

- 原项目 Point Your Destination! 由 MoloX 创建；本 fork 在其基础上增加可选 Voxy 支持、配置项与兼容性改进。
- Voxy 由 Cortex 开发；Neo-Voxy 移植由 JohnSnow 维护（基于 NHblock714 的 NeoForge 移植线）；Roxy 由 RasaNovum 开发；Just Zoom 由 Keksuccino 开发。本项目没有内置或再分发这些模组的代码或资源。
- 上游源码的许可声明存在歧义：Gradle 元数据写有 MIT，但上游仓库没有覆盖项目源码的独立 LICENSE 文件，只包含 NeoForge MDK 的模板许可。公开发布或再分发本 fork 的二进制前，请先核实并补齐上游许可授权；不要默认本项目代码可自由再分发。

## English quick start

**Point Your Destination! 1.2.4** adds spyglass waypoint marking for Minecraft 1.21.1 / NeoForge with optional Voxy or Distant Horizons LOD lookup. Xaero's Minimap is required. Voxy lookup works with both the official Voxy line (0.2.x, e.g. a Fabric build loaded via Roxy) and third-party Neo-Voxy ports (0.5.x, native NeoForge); install one of them, not both.

1. Install the jar in `mods` with Xaero's Minimap, plus optional Voxy/Roxy or Distant Horizons.
2. Hold right-click with a vanilla spyglass, aim, and left-click (the configurable mark key) to create a Xaero waypoint.
3. Use the scroll wheel to zoom while scoped; middle-click auto-zooms. Both keys are rebindable.
4. Open `Mods → Point Your Destination → Config → Automatic Waypoint Type` to choose **Destination** (default, saved immediately and persistent) or **Temporary** (session-only and not written to disk).
5. With Just Zoom 2.1.0 installed, its zoom key is ignored while using the spyglass. Releasing right-click hands control to Just Zoom immediately if its key is still physically held.

A live range/coordinate HUD is intentionally not included in 1.2.x because continuous LOD queries would add ongoing CPU and snapshot-allocation cost.

## Preview

![标记一个近处点位](assets/preview1.png)

![标记一个位于 LOD 区域的远处点位](assets/preview2.png)

![标记一个位于 LOD 区域的远处点位](assets/preview3.png)
