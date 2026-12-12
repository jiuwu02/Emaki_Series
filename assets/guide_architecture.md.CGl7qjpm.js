import{at as e,it as t,n,vt as r}from"./chunks/framework.D9OOHiq-.js";var i=JSON.parse(`{"title":"架构总览","description":"","frontmatter":{},"headers":[],"relativePath":"guide/architecture.md","filePath":"guide/architecture.md","lastUpdated":0}`),a={name:`guide/architecture.md`};function o(n,i,a,o,s,c){return r(),t(`div`,null,[...i[0]||=[e(`<h1 id="架构总览" tabindex="-1">架构总览 <a class="header-anchor" href="#架构总览" aria-label="Permalink to “架构总览”">​</a></h1><p>Emaki Series 采用共享基础设施架构: CoreLib 提供通用能力, 业务模块只实现各自的玩法规则. 模块之间通过静态 API 门面, 可选模块桥接, PDC 数据与 namespace layer 协作, 不直接改写彼此内部状态</p><h2 id="总体分层" tabindex="-1">总体分层 <a class="header-anchor" href="#总体分层" aria-label="Permalink to “总体分层”">​</a></h2><div class="emaki-mermaid" data-emaki-mermaid="Z3JhcGggVEIKICBTZXJ2ZXJbUGFwZXIgLyBCdWtraXQgMjYuMStdCiAgQ29yZVtFbWFraUNvcmVMaWJdCiAgQXR0cmlidXRlW0VtYWtpQXR0cmlidXRlXQogIEl0ZW1bRW1ha2lJdGVtXQogIEZvcmdlW0VtYWtpRm9yZ2VdCiAgU3RyZW5ndGhlbltFbWFraVN0cmVuZ3RoZW5dCiAgR2VtW0VtYWtpR2VtXQogIExldmVsW0VtYWtpTGV2ZWxdCiAgU2tpbGxzW0VtYWtpU2tpbGxzXQogIEFjY2Vzc29yeVtFbWFraUFjY2Vzc29yeV0KICBTdGF0aW9uW0VtYWtpU3RhdGlvbl0KICBDb29raW5nW0VtYWtpQ29va2luZ10KICBDb2RleFtFbWFraUNvZGV4XQogIFN0b3JhZ2VbRW1ha2lTdG9yYWdlXQogIE1vYnNbRW1ha2lNb2JzXQogIFN0cnVjdHVyZVtFbWFraVN0cnVjdHVyZV0KICBLaXRzW0VtYWtpS2l0c10KICBEdW5nZW9uW0VtYWtpRHVuZ2Vvbl0KICBEdW1teVtFbWFraUR1bW15XQogIE15dGhpY1tNeXRoaWNNb2JzXQogIFBBUElbUGxhY2Vob2xkZXJBUEldCiAgRWNvbm9teVtWYXVsdCAvIEV4Y2VsbGVudEVjb25vbXldCiAgQ3JhZnRbQ3JhZnRFbmdpbmUgLyBJdGVtc0FkZGVyIC8gTmV4b10KCiAgQ29yZSAtLT4gU2VydmVyCiAgQXR0cmlidXRlIC0tPiBDb3JlCiAgSXRlbSAtLT4gQ29yZQogIEZvcmdlIC0tPiBDb3JlCiAgU3RyZW5ndGhlbiAtLT4gQ29yZQogIEdlbSAtLT4gQ29yZQogIExldmVsIC0tPiBDb3JlCiAgU2tpbGxzIC0tPiBDb3JlCiAgQWNjZXNzb3J5IC0tPiBDb3JlCiAgU3RhdGlvbiAtLT4gQ29yZQogIENvb2tpbmcgLS0+IENvcmUKICBDb2RleCAtLT4gQ29yZQogIFN0b3JhZ2UgLS0+IENvcmUKICBNb2JzIC0tPiBDb3JlCiAgU3RydWN0dXJlIC0tPiBDb3JlCiAgS2l0cyAtLT4gQ29yZQogIER1bmdlb24gLS0+IENvcmUKICBEdW1teSAtLT4gQ29yZQoKICBGb3JnZSAtLuWxnuaAp+WGmeWFpS4tPiBBdHRyaWJ1dGUKICBTdHJlbmd0aGVuIC0u5bGe5oCn5YaZ5YWlLi0+IEF0dHJpYnV0ZQogIEdlbSAtLuWxnuaAp+WGmeWFpS4tPiBBdHRyaWJ1dGUKICBJdGVtIC0u5bGe5oCnL+aKgOiDvS4tPiBBdHRyaWJ1dGUKICBTa2lsbHMgLS7otYTmupAv5bGe5oCn5qOA5p+lLi0+IEF0dHJpYnV0ZQogIExldmVsIC0u562J57qn5bGe5oCn6LSh54yuLi0+IEF0dHJpYnV0ZQogIEFjY2Vzc29yeSAtLuWxnuaAp+i0oeeMruaPkOS+m+iAhS4tPiBBdHRyaWJ1dGUKICBBY2Nlc3NvcnkgLS7mioDog73mnaXmupAuLT4gU2tpbGxzCiAgU3RhdGlvbiAtLuS7k+W6k+WPluadkC/lj5HotKcuLT4gU3RvcmFnZQogIE1vYnMgLS7nlJ/nianlsZ7mgKcuLT4gQXR0cmlidXRlCiAgTW9icyAtLueUn+eJqeaKgOiDvS4tPiBTa2lsbHMKICBNb2JzIC0u5o6J6JC954mp5ZOBLi0+IEl0ZW0KICBMZXZlbCAtLk15dGhpY+e7j+mqjOadpea6kC4tPiBNeXRoaWMKICBTa2lsbHMgLS7mioDog73mlYjmnpwuLT4gTXl0aGljCiAgQ29yZSAtLuWNoOS9jeespi4tPiBQQVBJCiAgQ29yZSAtLue7j+a1ji4tPiBFY29ub215CiAgQ29va2luZyAtLuaWueWdly/nianlk4HmnaXmupAuLT4gQ3JhZnQKICBDb2RleCAtLmdhbWVwbGF5IOS6i+S7ti4tPiBDb3JlCiAgS2l0cyAtLueJqeWTgS/liqjkvZwvR1VJLi0+IENvcmUKICBEdW5nZW9uIC0u55Sf54mp5a6a5LmJLi0+IE1vYnMKICBEdW5nZW9uIC0u55Sf54mpL+aKgOiDvS4tPiBNeXRoaWMKICBEdW5nZW9uIC0u5Y2g5L2N56ymLi0+IFBBUEkK"><pre class="emaki-mermaid-src">graph TB
  Server[Paper / Bukkit 26.1+]
  Core[EmakiCoreLib]
  Attribute[EmakiAttribute]
  Item[EmakiItem]
  Forge[EmakiForge]
  Strengthen[EmakiStrengthen]
  Gem[EmakiGem]
  Level[EmakiLevel]
  Skills[EmakiSkills]
  Accessory[EmakiAccessory]
  Station[EmakiStation]
  Cooking[EmakiCooking]
  Codex[EmakiCodex]
  Storage[EmakiStorage]
  Mobs[EmakiMobs]
  Structure[EmakiStructure]
  Kits[EmakiKits]
  Dungeon[EmakiDungeon]
  Dummy[EmakiDummy]
  Mythic[MythicMobs]
  PAPI[PlaceholderAPI]
  Economy[Vault / ExcellentEconomy]
  Craft[CraftEngine / ItemsAdder / Nexo]

  Core --&gt; Server
  Attribute --&gt; Core
  Item --&gt; Core
  Forge --&gt; Core
  Strengthen --&gt; Core
  Gem --&gt; Core
  Level --&gt; Core
  Skills --&gt; Core
  Accessory --&gt; Core
  Station --&gt; Core
  Cooking --&gt; Core
  Codex --&gt; Core
  Storage --&gt; Core
  Mobs --&gt; Core
  Structure --&gt; Core
  Kits --&gt; Core
  Dungeon --&gt; Core
  Dummy --&gt; Core

  Forge -.属性写入.-&gt; Attribute
  Strengthen -.属性写入.-&gt; Attribute
  Gem -.属性写入.-&gt; Attribute
  Item -.属性/技能.-&gt; Attribute
  Skills -.资源/属性检查.-&gt; Attribute
  Level -.等级属性贡献.-&gt; Attribute
  Accessory -.属性贡献提供者.-&gt; Attribute
  Accessory -.技能来源.-&gt; Skills
  Station -.仓库取材/发货.-&gt; Storage
  Mobs -.生物属性.-&gt; Attribute
  Mobs -.生物技能.-&gt; Skills
  Mobs -.掉落物品.-&gt; Item
  Level -.Mythic经验来源.-&gt; Mythic
  Skills -.技能效果.-&gt; Mythic
  Core -.占位符.-&gt; PAPI
  Core -.经济.-&gt; Economy
  Cooking -.方块/物品来源.-&gt; Craft
  Codex -.gameplay 事件.-&gt; Core
  Kits -.物品/动作/GUI.-&gt; Core
  Dungeon -.生物定义.-&gt; Mobs
  Dungeon -.生物/技能.-&gt; Mythic
  Dungeon -.占位符.-&gt; PAPI
</pre></div><div class="note custom-block"><p class="custom-block-title custom-block-title-default">NOTE</p><p>装备技能 PDC 的编解码约定由 <code>EmakiSkillsApi</code> 的 <code>emaki.jiuwu.craft.skills.api.pdc</code> 包持有. Item, Forge, Gem, Strengthen 在构建时只嵌入该包并 relocate 到各自的运行时包名, 因此缺少 EmakiSkills 时技能 PDC 仍可正常读写</p></div><h2 id="corelib-的职责" tabindex="-1">CoreLib 的职责 <a class="header-anchor" href="#corelib-的职责" aria-label="Permalink to “CoreLib 的职责”">​</a></h2><p>CoreLib 是共享基础设施层. 它不承载某个玩法的核心规则, 也不持有领域协议, 只提供所有模块都会用到的能力:</p><ul><li><strong>调度与线程所有权</strong>: 统一的执行调度入口与线程归属约束, 并适配 Paper 与 Folia 两种平台后端</li><li><strong>异步文件服务</strong>: 异步任务调度, 文件读写与并发数据存储</li><li><strong>YAML 配置</strong>: 配置加载, 预检与安全迁移底座</li><li><strong>通用 PDC 工具</strong>: 在物品, 实体或玩家上保存结构化数据的底层读写能力</li><li><strong>GUI 系统</strong>: 统一菜单模板, 槽位按钮, 点击处理和会话状态</li><li><strong>动作系统</strong>: 发送消息, 执行命令, 播放声音, 发放物品, 扣费, 延迟, 概率, 条件控制</li><li><strong>表达式与条件</strong>: 在 YAML 中编写数值公式, 条件判断和概率规则</li><li><strong>物品来源系统</strong>: 识别 Vanilla, MMOItems, ItemsAdder, Nexo, Oraxen, EcoItems, CraftEngine, NeigeItems 等来源的物品</li><li><strong>经济桥接</strong>: 统一调用 Vault, ExcellentEconomy 等经济系统</li><li><strong>权重与随机</strong>: 加权随机选择等通用数学工具</li><li><strong>共享注册表</strong>: 动作, 命名空间, 层编解码, GUI 后端等注册中心</li><li><strong>结构化物品装配与展示协调</strong>: 把多个模块写入的物品层合并成最终名称, Lore 和属性展示</li><li><strong>运行库准备</strong>: 运行期依赖库的加载与准备</li></ul><h3 id="接口约定的归属" tabindex="-1">接口约定的归属 <a class="header-anchor" href="#接口约定的归属" aria-label="Permalink to “接口约定的归属”">​</a></h3><p>领域协议与扩展点由各业务模块持有, 改写配置或做二次开发时以下表归属为准:</p><table tabindex="0"><thead><tr><th>接口约定</th><th>当前唯一权威</th></tr></thead><tbody><tr><td>物品层预览 SPI (<code>ItemLayerPreviewProvider</code> / <code>ItemLayerPreviewRequest</code> 等)</td><td><code>EmakiItemApi</code> 的 <code>emaki.jiuwu.craft.item.api.preview</code></td></tr><tr><td>装备技能 PDC key 与编解码</td><td><code>EmakiSkillsApi</code> 的 <code>emaki.jiuwu.craft.skills.api.pdc.EquipmentSkillPdcCodec</code></td></tr><tr><td>属性 PDC 与属性服务接口约定</td><td><code>EmakiAttributeApi</code> 的 <code>emaki.jiuwu.craft.attribute.api.PdcAttributeAccess</code> 与完整 <code>PdcAttributePayload</code></td></tr></tbody></table><div class="important custom-block"><p class="custom-block-title custom-block-title-default">IMPORTANT</p><p>新代码必须直接使用上表的权威接口约定, 不要依赖 CoreLib 的转发或兼容层</p></div><h2 id="业务模块如何协作" tabindex="-1">业务模块如何协作 <a class="header-anchor" href="#业务模块如何协作" aria-label="Permalink to “业务模块如何协作”">​</a></h2><h3 id="通过硬依赖和软依赖" tabindex="-1">通过硬依赖和软依赖 <a class="header-anchor" href="#通过硬依赖和软依赖" aria-label="Permalink to “通过硬依赖和软依赖”">​</a></h3><ul><li>所有业务模块硬依赖 <code>EmakiCoreLib</code> (<code>paper-plugin.yml</code> 中声明为 <code>required: true</code>, <code>load: BEFORE</code>)</li><li>Attribute, Forge, Strengthen, Gem, Level, Skills, Item, Codex, Accessory, Station, Storage, Mobs 之间通过软依赖, 静态 API 门面或内部桥接协作. 例如 Station 软依赖 Storage (仓库取材), Accessory 软依赖 Item / Attribute / Skills, Mobs 软依赖 Attribute / Skills / Item, Dungeon 软依赖 EmakiTeam (可选队伍源, 缺失时回落内置组队)</li><li>软依赖不存在时, 插件主体可以加载, 但对应桥接功能不可用</li></ul><h3 id="通过静态-api-门面和桥接" tabindex="-1">通过静态 API 门面和桥接 <a class="header-anchor" href="#通过静态-api-门面和桥接" aria-label="Permalink to “通过静态 API 门面和桥接”">​</a></h3><p>Level, Gem, Skills, Item 等公开 API 采用静态门面加 bridge 的方式: 业务插件启用时安装 bridge, 停用时卸载 bridge; 外部插件先调用 <code>available()</code> 或对应 Provider 辅助类判断可用性, 再使用 API. Attribute 当前公开的开发者入口是 <code>emaki.jiuwu.craft.attribute.api.PdcAttributeAccess</code>, 取用路径为 <code>EmakiAttributeApi.extensions().pdc()</code> (没有 <code>PdcAttributeApiProvider</code> 这类辅助类), 玩家资源和战斗状态通过模块内部桥接与事件协作</p><p>静态门面加 bridge 的设计收益:</p><ul><li>可选模块未安装时, 其他模块可以降级运行</li><li>API 门面比内部实现更稳定</li><li>减少外部插件直接依赖实现类的风险</li></ul><h3 id="通过-pdc-和-namespace-layer" tabindex="-1">通过 PDC 和 namespace layer <a class="header-anchor" href="#通过-pdc-和-namespace-layer" aria-label="Permalink to “通过 PDC 和 namespace layer”">​</a></h3><p>装备成长系统的核心不变量是分层写入, 即每个模块只写入自己的 layer:</p><ul><li>Item 写入基础物品 ID, 套装, 基础属性</li><li>Forge 写入锻造结果, 品质或材料贡献</li><li>Strengthen 写入强化星级, 阶段和加成</li><li>Gem 写入插槽, 宝石和升级状态</li></ul><p>这些状态不得只拼接进最终 Lore, 必须以结构化数据保存, 由 CoreLib 读取各 layer 后统一重建名称, Lore, 属性 payload 与展示状态</p><p>该约束排除以下冲突:</p><ul><li>强化刷新时把宝石 Lore 覆盖掉</li><li>锻造修改名称时丢失自定义物品 ID</li><li>宝石提取后属性残留</li><li>多插件都在操作同一段 Lore 导致顺序混乱</li></ul><h2 id="典型装备数据流" tabindex="-1">典型装备数据流 <a class="header-anchor" href="#典型装备数据流" aria-label="Permalink to “典型装备数据流”">​</a></h2><div class="emaki-mermaid" data-emaki-mermaid="c2VxdWVuY2VEaWFncmFtCiAgcGFydGljaXBhbnQgUGxheWVyIGFzIOeOqeWutgogIHBhcnRpY2lwYW50IEl0ZW0gYXMgRW1ha2lJdGVtCiAgcGFydGljaXBhbnQgRm9yZ2UgYXMgRW1ha2lGb3JnZQogIHBhcnRpY2lwYW50IFN0ciBhcyBFbWFraVN0cmVuZ3RoZW4KICBwYXJ0aWNpcGFudCBHZW0gYXMgRW1ha2lHZW0KICBwYXJ0aWNpcGFudCBDb3JlIGFzIENvcmVMaWIgQXNzZW1ibHkKICBwYXJ0aWNpcGFudCBBdHRyIGFzIEVtYWtpQXR0cmlidXRlCgogIFBsYXllci0+Pkl0ZW06IOiOt+WPluiHquWumuS5ieijheWkhwogIEl0ZW0tPj5Db3JlOiDlhpnlhaXln7rnoYAgbGF5ZXIKICBQbGF5ZXItPj5Gb3JnZTog5L2/55So5Zu+57q45ZKM5p2Q5paZ6ZS76YCgCiAgRm9yZ2UtPj5Db3JlOiDlhpnlhaUgZm9yZ2UgbGF5ZXIKICBGb3JnZS0+PkF0dHI6IOWPr+mAieWGmeWFpeWxnuaApyBwYXlsb2FkCiAgUGxheWVyLT4+U3RyOiDlvLrljJboo4XlpIcKICBTdHItPj5Db3JlOiDlhpnlhaUgc3RyZW5ndGhlbiBsYXllcgogIFN0ci0+PkF0dHI6IOWPr+mAieWGmeWFpeW8uuWMluWxnuaApwogIFBsYXllci0+PkdlbTog5byA5a2UL+mVtuW1jC/ljYfnuqcKICBHZW0tPj5Db3JlOiDlhpnlhaUgZ2VtIGxheWVyCiAgR2VtLT4+QXR0cjog5Y+v6YCJ5YaZ5YWl5a6d55+z5bGe5oCnCiAgQ29yZS0tPj5QbGF5ZXI6IOmHjeW7uuWQjeensCwgTG9yZSwg5bGV56S65ZKM54q25oCBCg=="><pre class="emaki-mermaid-src">sequenceDiagram
  participant Player as 玩家
  participant Item as EmakiItem
  participant Forge as EmakiForge
  participant Str as EmakiStrengthen
  participant Gem as EmakiGem
  participant Core as CoreLib Assembly
  participant Attr as EmakiAttribute

  Player-&gt;&gt;Item: 获取自定义装备
  Item-&gt;&gt;Core: 写入基础 layer
  Player-&gt;&gt;Forge: 使用图纸和材料锻造
  Forge-&gt;&gt;Core: 写入 forge layer
  Forge-&gt;&gt;Attr: 可选写入属性 payload
  Player-&gt;&gt;Str: 强化装备
  Str-&gt;&gt;Core: 写入 strengthen layer
  Str-&gt;&gt;Attr: 可选写入强化属性
  Player-&gt;&gt;Gem: 开孔/镶嵌/升级
  Gem-&gt;&gt;Core: 写入 gem layer
  Gem-&gt;&gt;Attr: 可选写入宝石属性
  Core--&gt;&gt;Player: 重建名称, Lore, 展示和状态
</pre></div><h2 id="典型等级数据流" tabindex="-1">典型等级数据流 <a class="header-anchor" href="#典型等级数据流" aria-label="Permalink to “典型等级数据流”">​</a></h2><div class="emaki-mermaid" data-emaki-mermaid="c2VxdWVuY2VEaWFncmFtCiAgcGFydGljaXBhbnQgUGxheWVyIGFzIOeOqeWutgogIHBhcnRpY2lwYW50IExldmVsIGFzIEVtYWtpTGV2ZWwKICBwYXJ0aWNpcGFudCBTb3VyY2UgYXMg57uP6aqM5p2l5rqQCiAgcGFydGljaXBhbnQgQXR0ciBhcyBFbWFraUF0dHJpYnV0ZQogIHBhcnRpY2lwYW50IFBBUEkgYXMgUGxhY2Vob2xkZXJBUEkKCiAgUGxheWVyLT4+U291cmNlOiDlh7vmnYAsIOmHh+mbhiwg5ZCI5oiQLCDpkpPpsbzmiJYgTXl0aGljIERyb3AKICBTb3VyY2UtPj5MZXZlbDog5YaZ5YWl5oyH5a6a562J57qn57G75Z6L57uP6aqMCiAgTGV2ZWwtPj5MZXZlbDog6K6h566X6ZyA5rGCLCDoh6rliqjljYfnuqcsIOWlluWKseWSjOWKqOS9nAogIExldmVsLT4+QXR0cjog5Y+v6YCJ5Yi35paw562J57qn5bGe5oCn6LSh54yuCiAgTGV2ZWwtPj5QQVBJOiDmj5DkvpvnrYnnuqcsIOe7j+mqjCwg6L+b5bqm5ZKM5o6S6KGM5qac5Y2g5L2N56ymCg=="><pre class="emaki-mermaid-src">sequenceDiagram
  participant Player as 玩家
  participant Level as EmakiLevel
  participant Source as 经验来源
  participant Attr as EmakiAttribute
  participant PAPI as PlaceholderAPI

  Player-&gt;&gt;Source: 击杀, 采集, 合成, 钓鱼或 Mythic Drop
  Source-&gt;&gt;Level: 写入指定等级类型经验
  Level-&gt;&gt;Level: 计算需求, 自动升级, 奖励和动作
  Level-&gt;&gt;Attr: 可选刷新等级属性贡献
  Level-&gt;&gt;PAPI: 提供等级, 经验, 进度和排行榜占位符
</pre></div><p>Level 负责&quot;玩家为什么获得经验, 经验进入哪条成长线, 是否升级, 升级后执行什么奖励&quot;. 其他插件可以通过 CoreLib Action 或 Level API 把经验写入 Level, 不需要直接修改玩家数据文件</p><h2 id="典型技能数据流" tabindex="-1">典型技能数据流 <a class="header-anchor" href="#典型技能数据流" aria-label="Permalink to “典型技能数据流”">​</a></h2><div class="emaki-mermaid" data-emaki-mermaid="c2VxdWVuY2VEaWFncmFtCiAgcGFydGljaXBhbnQgUGxheWVyIGFzIOeOqeWutgogIHBhcnRpY2lwYW50IFNraWxscyBhcyBFbWFraVNraWxscwogIHBhcnRpY2lwYW50IEF0dHIgYXMgRW1ha2lBdHRyaWJ1dGUgQnJpZGdlCiAgcGFydGljaXBhbnQgTXl0aGljIGFzIE15dGhpY01vYnMKCiAgUGxheWVyLT4+U2tpbGxzOiDop6blj5HkuLvliqgv6KKr5Yqo5oqA6IO9CiAgU2tpbGxzLT4+U2tpbGxzOiDmo4Dmn6XlhrfljbQsIOadoeS7tiwg5qe95L2NLCDnrYnnuqcKICBTa2lsbHMtPj5BdHRyOiDmo4Dmn6XmiJbmtojogJfotYTmupAv5bGe5oCnCiAgQXR0ci0tPj5Ta2lsbHM6IOi/lOWbnuajgOafpee7k+aenAogIFNraWxscy0+Pk15dGhpYzog6LCD55SoIE15dGhpYyDmioDog70KICBNeXRoaWMtLT4+UGxheWVyOiDmiafooYzlrp7pmYXmioDog73mlYjmnpwK"><pre class="emaki-mermaid-src">sequenceDiagram
  participant Player as 玩家
  participant Skills as EmakiSkills
  participant Attr as EmakiAttribute Bridge
  participant Mythic as MythicMobs

  Player-&gt;&gt;Skills: 触发主动/被动技能
  Skills-&gt;&gt;Skills: 检查冷却, 条件, 槽位, 等级
  Skills-&gt;&gt;Attr: 检查或消耗资源/属性
  Attr--&gt;&gt;Skills: 返回检查结果
  Skills-&gt;&gt;Mythic: 调用 Mythic 技能
  Mythic--&gt;&gt;Player: 执行实际技能效果
</pre></div><p>Skills 负责&quot;能不能放, 什么时候放, 谁触发, 消耗什么&quot;, MythicMobs 负责&quot;技能实际产生什么效果&quot;. 该分工使既有 MythicMobs 技能配置继续生效, RPG 技能管理由 EmakiSkills 承担</p><h2 id="典型烹饪数据流" tabindex="-1">典型烹饪数据流 <a class="header-anchor" href="#典型烹饪数据流" aria-label="Permalink to “典型烹饪数据流”">​</a></h2><p>Cooking 与装备线不同, 关注的是世界状态:</p><ol><li>玩家与工位方块交互</li><li>Cooking 识别工位类型, 例如砧板, 炒锅, 研磨机, 蒸锅</li><li>读取玩家手持物, 工位内部状态和配方条件</li><li>更新工位状态, 例如加入材料, 翻炒, 加水, 加燃料</li><li>满足配方后发放产物或执行动作</li><li>将工位状态按世界坐标保存, 重启后恢复</li></ol><h2 id="典型图鉴数据流" tabindex="-1">典型图鉴数据流 <a class="header-anchor" href="#典型图鉴数据流" aria-label="Permalink to “典型图鉴数据流”">​</a></h2><p>Codex 把玩法目标映射为原版 Advancement:</p><ol><li><code>advancements/*.yml</code> 定义成就页, 根节点和子节点, 节点 key 形如 <code>emakicodex:&lt;page&gt;/&lt;node&gt;</code></li><li>Codex 将节点注册为原版 Advancement</li><li>节点通过命令, CoreLib 动作, 公开 API 或 <code>triggers.entries</code> 中的 CoreLib 共享 gameplay 事件 (击杀, 合成, 熔炉取出, 钓鱼, 酿造, 驯服, 破坏方块等) 被授予</li><li>节点首次完成时执行 <code>actions.complete</code> 中的 CoreLib 动作</li><li>安装 PacketEvents 时, 可额外向客户端注入成就树坐标</li></ol>`,39)]])}var s=n(a,[[`render`,o]]);export{i as __pageData,s as default};