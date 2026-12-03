# Kizuna Meridian Debug Addon

这是仅供管理员使用的调试库，模组 ID 为 `meridian_debug`。它读取已安装身体宿主的权威快照，不复制身体账本。

## 功能

- `meridian_debug:limb_lens`：手持时每 10 tick 显示准星实体的部位 HP、状态、总 HP、体力和真元；右键打印完整快照。
- `meridian_debug:aggro_link`：选择两个可攻击生物，持续覆盖其攻击目标；普通右键互相仇恨，潜行右键建立单向仇恨。牵引只改攻击目标；类人生物的功法不伤同伴，除非对方正是自己的敌人，所以同伴（例如都不在队伍里的两只 `#minecraft:illager_friends` 袭击者）牵引成互相仇恨后也会互打，不用先分队。

指令统一挂在 Framework 的 `/meridian` 根下，权限都是 2，完整路径、权限与归属见 [Framework 指令页](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/wiki/Commands)。本库登记的节点如下，省略 `[targets]` 时作用于执行者本人：

- `/meridian watch damage on|off [targets]`：记录自己参与的双向伤害，包含来源、命中部位、原始与结算剂量和部位剩余 HP。部位伤害溢出时追加原始余量、来源系数和各接收部位的 HP 损失；全身无部位可承受的余量单独标注。日志读取同一事务的固定回执，即使图腾随后恢复血量也保留原始分配事实。`off` 按目标关闭，目标删空即停止。
- `/meridian watch leap on|off [targets]`：每次服务端付费起跳记一行。成功的格式为 `跃步 LEAP 落点=<地面类型> x y z，做功=[组织=焦耳, …]`；被拒的格式为 `跃步被拒：<原因>`。等待落地间隔不记。
- `/meridian body heal [targets] [all|health|stamina]`：按目标恢复；省略模式时执行 `all`，`all` 同时补满真元。
- `/meridian body heal [targets] limb <部位> [数值]`：按目标身体的实际部位 ID 恢复。
- `/meridian body revive [targets]`：复活死态身体；复用 Human 数据中的复活费用（初值一年）和 Framework 健康事务。最低 10% HP、肌肉满疲劳，寿元不足仍扣到零并提示，活体拒绝。它直接复活身体，不替代原版玩家死亡界面的重生按钮。
- `/meridian body status [target] full`：经 Human 的公开入口挂在 `body status` 下，显示境界、真元、寿元、肢体力量和最高疲劳；过长详情写入游戏运行目录下的 `logs/meridian/`，聊天栏给出文件的绝对路径。
- `/meridian qi fill [targets] [<经脉> [数量]]`：补满内腔；指定经脉时只补该脉，带数量时把该脉补到这一总量，只补差额不扣除。
- `/meridian qi set [targets] <数量> [<经脉|all> lumen|wall <密度>]`：覆盖真元库存，总量由 Framework 按各经脉可用体积分配；省略后段时覆盖全身内腔为游离态。宿主拒绝时原样报告失败码。玩家与类人生物都可作目标。
- `/meridian technique forget [targets] <功法 ID>`：直接遗忘目录功法；ID 按原版标识符读取，带命名空间，例如 `meridian_basic_techniques:light_step`。`technique cooldown clear [targets]` 清空冷却；`technique status [target]` 查看当前施放阶段（WARMUP/ACTIVE/RECOVERY）、最近一次失败码、已学和冷却。学习功法由 Technique 登记（`technique learn`）。
- `/meridian humanoid aggro <A> <B> [mutual|oneway]`：设置仇恨方向；`/meridian humanoid aggro clear [targets]` 清除覆盖，省略目标时清除全部（仇恨链接只连生物，不含玩家）。仇恨覆盖让位给魅惑：覆盖的哪一头被魅惑了，这条覆盖自动解除，并在下命令（或用牵引器）的玩家聊天栏提示一句；醒了以后不会自己恢复，要再设一次。
- `/meridian debug fatigue set [targets] <组织 ID|标签|all> <比例>` / `fatigue clear [targets] <组织 ID|标签|all>`：按 Framework 事务设置或清零组织疲劳。标签含冒号，需加引号，例如 `fatigue set @s "human:leg_muscle" 0.5`；补全直接给出带引号的文本。

省略目标与给出单个词的写法共用一个位置：`/meridian qi fill <词>` 先按在线玩家名认，是在线玩家就补满他全身（控制台、命令方块也能这样写）；不是在线玩家才按执行者自己的经脉解析。控制台写的词不是在线玩家名时报错；`qi fill <玩家名> <数量>` 也报错，给玩家补某条经脉要写 `/meridian qi fill <玩家> <经脉> [数量]`，或用选择器。

## 命令与补全来源

| 命令参数 | 补全来源 |
| --- | --- |
| `[targets]` | 原版实体选择器 |
| `watch damage`、`watch leap` | literal：`on`、`off` |
| `body heal` 模式 | literal：`all`、`health`、`stamina` |
| `body heal ... limb 部位` | 目标身体快照的 `BodyStructure.parts` |
| `body status ... full` | literal |
| `qi fill`、`qi set` 经脉 | 目标身体快照的经脉 ID；`qi set` 另给 `all` |
| `qi set ...` 账户 | literal：`lumen`、`wall` |
| `technique forget` 功法 | 当前已加载功法目录的书、卷和式 ID |
| `technique cooldown` | literal：`clear` |
| `humanoid aggro` | 原版实体选择器；literal：`clear`、`mutual`、`oneway` |
| `debug fatigue ... 组织` | 目标身体快照中的组织 ID 与标签；含冒号的值补全为带引号文本 |

## 宿主接口

Debug 不用 Mixin，也不借用其他附属的包名。它只调用各宿主公开的调试入口和协议入口，这些入口都标注「调试用途，不进正式玩法」，权限检查留在本库命令层。

| 用途 | 入口 |
| --- | --- |
| 身体快照、疲劳、治疗、复活 | `meridian_health_host` 健康宿主协议入口 |
| 玩家真元覆盖与补满 | Human `HumanDebugHost.debugQi(player, DebugQi)` |
| 类人真元覆盖与补满 | Threatening `HumanoidHealthHost.debugQi(entity, DebugQi)` |
| 功法进度读写 | 功法库 `TechniqueHostEntrypoint` |
| 最近一次施放失败 | 功法库 `TechniqueFabric.CAST_OBSERVED` |
| 跃步日志 | 功法库 `TechniqueLeaps.addLeapListener` |

## 依赖

运行时硬依赖 Meridian Mod Framework、Human、Vanilla-Damage 和 Vanilla Humanoid Threatening；这些附属缺失时不提供降级路径。Java 25、Minecraft 26.2、Fabric Loader 0.20.1。

构建时 Framework、功法库、Human、Vanilla-Damage 与 Threatening 在 `settings.gradle` 中按 Framework 统一装配清单以源码组合（`kizunaWorkspace.includeSource`），版本取自 Framework 的版本目录；GameTest 复用 Framework 的 `full-assembly.gradle` 装入整套产物，未组合的其余仓库读取各自已构建的安装 JAR。

## 验证

```text
./gradlew test build :fabric:runGametest
```

`fabric/build.gradle` 让 `remapJar` 先删 `fabric/build/loom-cache/temp/modprocessing`。Loom 只按坐标复用这里的嵌套 JAR，SNAPSHOT 坐标不变时会把旧的 server JAR 打进发布 JAR。

`DebugCommandGameTest` 经真实命令树覆盖以下行为：
- 学会后可施放，忘记后按 `NOT_KNOWN` 拒绝；
- 清冷却后可立即再施放；
- 状态输出包含阶段和失败码；
- 一次跃步恰好记一行；
- 身体摘要包含境界和真元；
- 按标签设置疲劳后数值与设定一致；
- 每条新命令的 Tab 补全；
- 新生成的真炁卫道士可以 `qi set` 并补满。

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。
