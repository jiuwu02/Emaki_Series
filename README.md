# Emaki Series

Emaki Series 是一组面向 Minecraft Paper 系服务端的 Java 插件, 采用多模块 Gradle 工程组织.项目以 `EmakiCoreLib` 为共享基础库, 向上承载属性战斗, 装备成长, 技能, 烹饪, 制作, 图鉴, 仓库与自定义生物等 RPG 玩法模块

当前源码版本线为: `EmakiCoreLib 5.0.25`, `EmakiAttribute 5.0.16`, `EmakiForge 5.0.10`, `EmakiStrengthen 5.0.11`, `EmakiCooking 5.0.10`, `EmakiGem 3.0.9`, `EmakiSkills 3.0.12`, `EmakiItem 3.0.15`, `EmakiLevel 2.0.9`, `EmakiCodex 2.0.8`, `EmakiStorage 2.0.10`, `EmakiStation 2.0.10`, `EmakiAccessory 2.0.8`, `EmakiMobs 2.0.10`, `EmakiStructure 1.0.13`, `EmakiDungeon 1.0.75`, `EmakiKits 1.0.10`, `EmakiTeam 1.0.11`, `EmakiChat 1.0.7`, `EmakiDummy 1.0.9`, `EmakiNms 1.0.2`

## 模块概览

| 模块              | 当前版本 | 角色       | 说明                                                                                  |
| ----------------- | -------- | ---------- | ------------------------------------------------------------------------------------- |
| `EmakiCoreLib`    | `5.0.25`   | 核心基础库 | 提供 GUI, 动作系统, 物品源桥接, 物品装配, 表达式, YAML, PDC, 经济桥接与共享运行时能力 |
| `EmakiAttribute`  | `5.0.16`  | 属性系统   | 提供 RPG 属性, 三系伤害, 资源状态, PDC 属性接入, 条件检查, 快照调试与战斗反馈能力     |
| `EmakiForge`      | `5.0.10`  | 锻造系统   | 提供配方驱动锻造, 品质随机, 材料贡献, 图鉴, 编辑器, 结果组装与 PDC 属性写入能力       |
| `EmakiStrengthen` | `5.0.11`  | 强化系统   | 提供星级强化, 成功率配置, 锻印 / 里程碑, 强化 GUI, 材料消耗与强化层刷新能力           |
| `EmakiCooking`    | `5.0.10`  | 烹饪系统   | 提供多类世界工位运行时, 配方判定, 输入限制, 展示与状态持久化能力                      |
| `EmakiGem`        | `3.0.9`  | 宝石系统   | 提供装备开孔, 宝石镶嵌, 取出, 升级, 装备模板, 宝石定义与可选属性系统接入能力          |
| `EmakiSkills`     | `3.0.12`  | 技能系统   | 提供主动技能槽位, 被动触发器, 施法模式, 冷却与 MythicMobs / Attribute 桥接能力        |
| `EmakiItem`       | `3.0.15`   | 物品系统   | 提供自定义物品定义, 原版组件, 修复, 自动更新, 套装, 触发器与物品状态管理能力          |
| `EmakiLevel`      | `2.0.9`  | 等级系统   | 提供多等级类型, 经验来源, 升级需求, PDC, 占位符与跨模块成长桥接                       |
| `EmakiCodex`      | `2.0.8`  | 图鉴系统   | 提供图鉴, 进度追踪, Gameplay Event 条件, 奖励与客户端成就提示桥接                     |
| `EmakiStorage`    | `2.0.10`  | 仓库系统   | 提供分页 GUI 仓库, 单槽大额存量, 容量档位与权限, 付费解锁与存取事件                   |
| `EmakiStation`    | `2.0.10`  | 制作工位   | 提供世界制作工位, 制作队列与开销, 配方与材料清单, 装备拆解与产出回收                  |
| `EmakiAccessory`  | `2.0.8`  | 饰品系统   | 提供饰品部位与槽位展开, 饰品套装, 唯一性与死亡掉落策略, 属性系统接入                  |
| `EmakiMobs`       | `2.0.10`  | 生物系统   | 提供自定义生物, 刷新规则, 掉落表, 技能行为与 Attribute / Skills / Item 集成            |
| `EmakiStructure`  | `1.0.13`  | 结构系统   | 提供结构框选导出, 模板按朝向放置, 多方块交互定义与原版结构替换能力                    |
| `EmakiDungeon`    | `1.0.75` | 组队副本   | 提供模板克隆副本世界, 队伍挑战流程, 次数限制, 奖励暂存与评分结算, 以及 `type: random` 随机地牢生成能力                  |
| `EmakiKits`       | `1.0.10` | 礼包系统   | 提供配置驱动的礼包定义, 奖励发放, CDK, 自选礼包与购买能力                            |
| `EmakiTeam`     | `1.0.11` | 组队系统   | 提供队伍创建与邀请申请, 角色分配, 队伍频道, 队伍传送与组队加成能力                            |
| `EmakiChat`     | `1.0.7`  | 聊天系统   | 提供多频道聊天与路由, 违禁词过滤与禁言, 私聊与消息队列, 审计查询能力                          |
| `EmakiDummy`      | `1.0.9`  | 假人测试   | 提供基于 MCProtocolLib 的协议假人与场景脚本测试能力                                  |
| `EmakiNms`        | `1.0.2`   | 世界桥运行库 | 非插件运行库: 提供 NMS 世界桥接实现, 由 EmakiCoreLib 运行时下载装载, 不放入 `plugins/`          |

除上述运行时模块外, 仓库还包含各模块对应的 `Emaki*Api` 编译期契约模块.装备技能 PDC 协议不是独立模块, 而是 `EmakiSkillsApi` 的 `emaki.jiuwu.craft.skills.api.pdc` 包, 由需要它的运行时模块在 shade 时嵌入并 relocate.这些 Api 模块不是服务器插件, 不要放入 `plugins/`

## 技术基线

| 项目       | 说明                                       |
| ---------- | ------------------------------------------ |
| Java       | `25`                                       |
| 服务端 API | `Paper API 26.1.2.build.74-stable`           |
| 描述符基线 | `api-version: "26.1"`                       |
| Folia      | 20 份 `paper-plugin.yml` 描述符均声明 `folia-supported: true`, 全部插件都有用户在 Folia 上实机测试, 表现与 Paper 一致 |
| 文本组件   | `Adventure 4.26.1`                         |
| 构建工具   | 多模块 Gradle 工程 (wrapper 固定 Gradle 9.8.0)      |
| 许可证     | `GPL-3.0-only`                             |

## 模块关系

```text
EmakiCoreLib
├── EmakiAttribute
├── EmakiItem
├── EmakiForge
├── EmakiStrengthen
├── EmakiGem
├── EmakiLevel
├── EmakiSkills
├── EmakiCooking
├── EmakiCodex
├── EmakiStorage
├── EmakiStation
├── EmakiAccessory
├── EmakiMobs
├── EmakiStructure
├── EmakiDungeon
├── EmakiKits
├── EmakiTeam
├── EmakiChat
├── EmakiDummy
└── EmakiNms
```

- `EmakiCoreLib` 是所有业务模块的强依赖, 负责共享 GUI, 动作, 物品源, 配置, 经济, PDC 与运行时服务
- `EmakiAttribute` 可独立提供属性与战斗计算, 也可接收 Item / Forge / Strengthen / Gem 通过 PDC 写入的属性
- `EmakiItem` 负责稳定物品 ID, 原版数据组件, 修复, 更新, 套装与触发器
- `EmakiForge` 通过 CoreLib 装配物品, 读取材料来源, 并可选写入 EmakiAttribute 属性数据
- `EmakiStrengthen` 通过配方系统为装备附加强化层, 并可选把强化属性接入 EmakiAttribute
- `EmakiGem` 通过装备模板, 开孔器和宝石定义提供可组合装备成长, 可选把宝石属性接入 EmakiAttribute
- `EmakiLevel` 管理多类型等级与经验, 并向占位符, 动作, 属性和 MythicMobs 桥接成长状态
- `EmakiSkills` 通过技能解锁, 主动触发器, 被动触发器, 技能等级, 技能传参与施法模式承接技能管理, 并可桥接 MythicMobs 与 EmakiAttribute
- `EmakiCooking` 通过 CoreLib 的物品源, 动作系统, 方块桥接与结构化展示能力承接世界工位玩法
- `EmakiCodex` 基于 CoreLib Gameplay Event 通道记录图鉴, 进度和奖励
- `EmakiStorage` 提供分页 GUI 仓库与单槽大额存量, 容量档位与付费解锁通过 CoreLib 经济桥接结算
- `EmakiStation` 通过 CoreLib 的物品源与方块桥接承载世界制作工位, 支持制作队列与装备拆解回收, 可选接入 EmakiStorage 存取产物
- `EmakiAccessory` 把饰品部位展开成槽位并管理穿戴状态, 可选把饰品与套装属性接入 EmakiAttribute
- `EmakiMobs` 通过 YAML 定义自定义生物, 刷新规则, 掉落表与技能行为, 并可接入 Attribute, Skills 和 Item
- `EmakiStructure` 提供结构模板导出与放置, 多方块交互定义, 并可桥接 MythicMobs 生物点位与第三方方块物品插件
- `EmakiDungeon` 提供组队副本世界与挑战流程, 桥接 MythicMobs, PlaceholderAPI 与 BetterHUD
- `EmakiKits` 通过 CoreLib 物品源与动作系统发放礼包奖励, 覆盖入服, 周期, CDK, 自选与购买场景
- `EmakiDummy` 基于 MCProtocolLib 登录协议假人, 用于场景脚本与压力测试
- `EmakiNms` 是 NMS 世界桥运行库 (Folia 调度与世界挂载等桥接实现), 不放入 `plugins/`, 由 EmakiCoreLib 运行时下载装载

## 仓库结构

```text
Project/
├── EmakiCoreLib/          # 核心基础库
├── EmakiAttribute/        # 属性与战斗系统
├── EmakiItem/             # 自定义物品系统 (私有模块,.key 门控)
├── EmakiForge/            # 锻造系统
├── EmakiStrengthen/       # 强化系统
├── EmakiGem/              # 装备宝石系统 (私有模块,.key 门控)
├── EmakiLevel/            # 等级成长系统
├── EmakiSkills/           # 主动/被动技能系统 (私有模块,.key 门控)
├── EmakiCooking/          # 烹饪系统
├── EmakiCodex/            # 图鉴与进度系统
├── EmakiStorage/          # 仓库系统 (私有模块,.key 门控)
├── EmakiStation/          # 制作工位与拆解系统
├── EmakiAccessory/        # 饰品系统 (私有模块,.key 门控)
├── EmakiMobs/             # 自定义生物系统
├── EmakiStructure/        # 结构生成与多方块交互 (私有模块,.key 门控)
├── EmakiDungeon/          # 组队副本系统
├── EmakiKits/             # 礼包系统
├── EmakiTeam/             # 组队系统
├── EmakiChat/             # 聊天系统
├── EmakiDummy/            # 协议假人与场景测试
├── EmakiNms/             # NMS 世界桥运行库 (非插件, CoreLib 运行时下载装载)
├── Emaki*Api/             # 各模块编译期 API 契约 (不部署到服务器)
│                          #   装备技能 PDC 协议在 EmakiSkillsApi 的 api.pdc 包内
├── settings.gradle        # 模块清单 (默认 34 个 + .key 门控的 6 个私有模块, 含 .key 私有共 40 个)
├── build.gradle           # 根构建脚本: 共享编译 / javadoc / shade 约定
├── gradle/libs.versions.toml  # 版本目录: 依赖版本的唯一来源
└── gradlew, gradlew.bat   # Gradle wrapper (固定 Gradle 9.8.0)
```

私有模块由根目录的 `.key` 标记门控 (而非 Maven profile): `settings.gradle` 仅在仓库根目录存在 `.key` 文件时纳入 `EmakiSkills`, `EmakiGem`, `EmakiItem`, `EmakiStorage`, `EmakiStructure`, `EmakiAccessory` 六个模块.`.key` 被 `.gitignore` 忽略且不受 git 跟踪, 因此新克隆的仓库默认不存在该文件, 此时构建默认的 34 个项目模块而不报错; 这是受支持的合法状态, 需要私有模块时在仓库根目录创建空文件 `.key` 即可

## 默认资源定位

- `EmakiCoreLib`: 共享配置位于 `EmakiCoreLib/src/main/resources/config.yml`; 各业务插件的共享 GUI 位于自己的 `gui/` 目录, 物品定义统一使用 canonical `item.source` / `item.amount` / `item.components` 结构
- `EmakiAttribute`: 属性, 伤害类型, 条件与 Lore 格式配置位于 `attributes/*.yml`, `damage_types/*.yml`, `conditions/*.yml`, `lore_formats/*.yml`, 默认档案位于 `config.yml > default_profile`
- `EmakiItem`: 物品与套装定义位于 `items/`, `sets/`; 物品定义使用 `item.source` / `item.amount` / `item.components`
- `EmakiForge`: 锻造配方, GUI 与语言资源位于 `recipes/`, `gui/`, `lang/` 等目录, 当前重点围绕材料批次, 容量与结果装配链路
- `EmakiStrengthen`: 默认强化配方位于 `recipes/*.yml` (内置 `example_recipe.yml`, `example_branch_recipe.yml` 与 `example_armor_recipe.yml`), 强化定义目录为 `enhancement_recipes/`, 广播与全局成功率位于 `config.yml`
- `EmakiGem`: 宝石, 装备模板, 开孔器与 GUI 资源位于 `gems/`, `items/`, `gui/gem/`, `gui/open/` 与 `config.yml` (升级界面复用 `gui/gem/` 模板)
- `EmakiLevel`: 等级类型, 经验来源与升级需求位于 `types/`, `sources/`, `requirements.yml` 与 `config.yml`
- `EmakiSkills`: 技能, GUI, 主动/被动触发器配置位于 `skills/`, `gui/` 与 `config.yml`, 技能效果本体通过 MythicMobs 配置桥接; 技能配置可通过 `variables` 注入 `<skill.var.xxx>`, 并使用与宝石/强化一致的 `upgrade` 风格配置技能升级
- `EmakiCooking`: 配方按工位分目录位于 `recipes/<station>/` (砧板, 炒锅, 研磨机, 蒸锅, 烤炉, 榨汁机, 发酵桶), 另有 `nutrition/`, `item_adjustments/` 与 `gui/`; 工位运行时状态保存在数据目录的 `data/stations/`
- `EmakiCodex`: 图鉴, 分类, 进度规则与奖励资源位于模块配置目录及对应 definitions 文件中
- `EmakiMobs`: 生物定义, 掉落表与刷新规则分别位于 `mobs/`, `loot_tables/`, `spawn_rules/`, 技能行为与目标选择器配置位于模块资源目录中

## 物品配置格式

当前 `EmakiItem` 物品定义使用 canonical `item.source`, `item.amount`, `item.components` 结构: 来源写在 `item.source`, 数量写在 `item.amount`, 名称, Lore, 模型数据与组件写在 `item.components`

## EmakiItem 套装状态

套装 membership 的可见性与合法激活件数分开计算: 物品只要声明了可用套装 ID, 就会保留该套装的 `0/N` 状态; 只有真实解析到套装部件且同时匹配物品 `equip_slot` 与部件 `slot` 的装备才计入激活件数.缺失套装定义会被安全隔离并写入 `set` DEBUG, 不会制造空状态, 套装效果或破坏性写回

## EmakiSkills 技能参数与升级

- `variables` 用于配置释放技能时注入 MythicMobs 的变量, MythicMobs 技能中推荐使用 `<skill.var.damage>`, `<skill.var.radius>`, `<skill.var.emaki_skill_level>` 读取
- `upgrade` 是技能升级的唯一配置入口, 字段风格对齐 `EmakiGem` / `EmakiStrengthen`: `enabled`, `max_level`, `gui_template`, `economy.currencies`, `success_rates`, `failure_penalty`, `levels`
- `upgrade.levels.<target_level>` 表示升级到该等级的材料, 经济覆盖, 成功率覆盖与成功/失败动作
- 玩家技能等级由 `EmakiSkills` 持久化到玩家档案的 `skill_levels.<skill_id>.level`, 未开启升级的技能等级固定为 `1`
- 第一版升级入口提供命令 `/eskills upgrade <skill>`; 管理命令为 `/eskills level get|set|add <player> <skill> [value]`

## 构建方式

在仓库根目录执行 (Java `25`; 构建前将 `JAVA_HOME` 指向你的 JDK 25 安装):

```bash
./gradlew build
```

常用本地编译检查:

```bash
./gradlew compileJava
```

跳过测试打包:

```bash
./gradlew build -x test
```

构建产物输出到各模块的 `build/libs/` 目录.运行时模块产出 `EmakiXxx-<版本>.jar` (可部署的 shaded 插件 Jar) 与不带 shade 的 `EmakiXxx-<版本>-plain.jar`; API 模块产出 `emaki-xxx-api-<版本>.jar` 及配套 `-sources`, `-javadoc` Jar.`./gradlew publishToMavenLocal` 可将 API 构件安装到本地 Maven 仓库 (替代原 `mvn install`).服务器只安装插件运行时 Jar; `emaki-*-api` 是供第三方开发者使用的编译期依赖

## 安装与首次检查

1. 使用 Java `25` 和 Paper `26.1+` (或兼容的 Paper 系服务端)
2. 将 `EmakiCoreLib-*.jar` 与所需的运行时模块 Jar 放入服务器 `plugins/`
3. 不要将 `emaki-*-api-*.jar` 放入 `plugins/`; API Jar 仅用于开发者编译依赖
4. 启动服务器后, 可执行 `/ecorelib check` 检查已加载模块与配置预检结果

## Maven 仓库

各模块 API 构件发布在 CrypticLib Maven 仓库中.仓库浏览目录:

[Emaki API artifacts](https://repo2.crypticlib.com/releases/emaki/jiuwu/craft/)

Maven 配置使用以下仓库地址:

```xml
<repositories>
  <repository>
    <id>jiuwu-releases</id>
    <url>https://repo2.crypticlib.com/releases/</url>
  </repository>
</repositories>
```

例如引用 `EmakiCoreLibApi`:

```xml
<dependency>
  <groupId>emaki.jiuwu.craft</groupId>
  <artifactId>emaki-corelib-api</artifactId>
  <version>5.0.24</version>
  <scope>provided</scope>
</dependency>
```

API Jar 仅作为 `provided` 编译依赖使用, 不要安装到服务器, 也不要 shade 或 relocate 到自己的插件中

## 文档

- 项目文档: [Emaki Series Docs](https://jiuwu02.github.io/Emaki_Series/)

## 开源许可

本项目采用 `GNU General Public License v3.0` 开源发布

---

> [!NOTE]
> 本项目 Wiki 文档由 Codex 阅读项目源代码后整理生成, 使用模型为 GPT-5.6-SOL MAX 模式
> 如有问题, 请联系项目维护者, 或在 Discord 服务器中反馈

[Join Discord Community](https://discord.gg/FV4GFQbvCM) | [QQ Group](https://qm.qq.com/q/GqGrzHp0wU)
