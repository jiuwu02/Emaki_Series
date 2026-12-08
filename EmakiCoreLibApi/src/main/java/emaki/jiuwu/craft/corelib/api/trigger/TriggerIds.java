package emaki.jiuwu.craft.corelib.api.trigger;

/**
 * 标准触发器 ID 的跨模块常量面
 *
 * <p>这些字符串是配置契约: 管理员在技能与物品的 YAML 中按同一套 ID 声明触发条件,
 * 因此它们属于对外发布契约而非实现细节, 放在 api 模块供各模块共享</p>
 *
 * <h2>声明源</h2>
 *
 * <p>每个常量从 {@link CoreTriggerKind} 取值, 不再各自维护字面量. 枚举同时承载显示名键,
 * 分类, 互斥关系与上下文变量清单, 因此改名或增删触发器只改枚举一处</p>
 *
 * <h2>为什么常量与注册表分离</h2>
 *
 * <p>触发器的**分发机制** (注册表, 派发器, 冲突仲裁) 留在 CoreLib runtime,
 * 而**ID 常量**被 Item 与 Skills 共同引用
 * 把常量提到 api 后, 只引用 ID 的模块不必依赖分发机制的实现类型</p>
 *
 * <h2>不做什么</h2>
 *
 * <p>本类只声明 ID, **不承载启用状态, 显示名或分类**
 * 那些是 runtime 注册表按配置解析出的运行期数据, 不是编译期常量</p>
 */
public final class TriggerIds {

    /** 左键点击 */
    public static final String LEFT_CLICK = CoreTriggerKind.LEFT_CLICK.id();

    /** 右键点击 */
    public static final String RIGHT_CLICK = CoreTriggerKind.RIGHT_CLICK.id();

    /** Shift + 左键点击 */
    public static final String SHIFT_LEFT_CLICK = CoreTriggerKind.SHIFT_LEFT_CLICK.id();

    /** Shift + 右键点击 */
    public static final String SHIFT_RIGHT_CLICK = CoreTriggerKind.SHIFT_RIGHT_CLICK.id();

    /** 按 Q 丢弃 */
    public static final String DROP_Q = CoreTriggerKind.DROP_Q.id();

    /** 快捷栏切换, 槽位由上下文变量 slot 给出 */
    public static final String HOTBAR = CoreTriggerKind.HOTBAR.id();

    /** 左键点击空气 */
    public static final String LEFT_CLICK_AIR = CoreTriggerKind.LEFT_CLICK_AIR.id();

    /** 右键点击空气 */
    public static final String RIGHT_CLICK_AIR = CoreTriggerKind.RIGHT_CLICK_AIR.id();

    /** 右键点击方块 */
    public static final String RIGHT_CLICK_BLOCK = CoreTriggerKind.RIGHT_CLICK_BLOCK.id();

    /** 发起攻击 */
    public static final String ATTACK = CoreTriggerKind.ATTACK.id();

    /** 受到伤害 */
    public static final String DAMAGED = CoreTriggerKind.DAMAGED.id();

    /** 受到实体伤害 */
    public static final String DAMAGED_BY_ENTITY = CoreTriggerKind.DAMAGED_BY_ENTITY.id();

    /** 死亡 */
    public static final String DEATH = CoreTriggerKind.DEATH.id();

    /** 左键点击实体 */
    public static final String LEFT_CLICK_ENTITY = CoreTriggerKind.LEFT_CLICK_ENTITY.id();

    /** 造成伤害 */
    public static final String DAMAGE_DEALT = CoreTriggerKind.DAMAGE_DEALT.id();

    /** 击杀实体 */
    public static final String KILL_ENTITY = CoreTriggerKind.KILL_ENTITY.id();

    /** 击杀玩家 */
    public static final String KILL_PLAYER = CoreTriggerKind.KILL_PLAYER.id();

    /** 射出弓箭 */
    public static final String SHOOT_BOW = CoreTriggerKind.SHOOT_BOW.id();

    /** 箭命中目标 */
    public static final String ARROW_HIT = CoreTriggerKind.ARROW_HIT.id();

    /** 箭落地 */
    public static final String ARROW_LAND = CoreTriggerKind.ARROW_LAND.id();

    /** 投出三叉戟 */
    public static final String SHOOT_TRIDENT = CoreTriggerKind.SHOOT_TRIDENT.id();

    /** 三叉戟命中目标 */
    public static final String TRIDENT_HIT = CoreTriggerKind.TRIDENT_HIT.id();

    /** 三叉戟落地 */
    public static final String TRIDENT_LAND = CoreTriggerKind.TRIDENT_LAND.id();

    /** 破坏方块 */
    public static final String BREAK_BLOCK = CoreTriggerKind.BREAK_BLOCK.id();

    /** 放置方块 */
    public static final String PLACE_BLOCK = CoreTriggerKind.PLACE_BLOCK.id();

    /** 丢弃物品 */
    public static final String DROP_ITEM = CoreTriggerKind.DROP_ITEM.id();

    /** Shift + 丢弃物品 */
    public static final String SHIFT_DROP_ITEM = CoreTriggerKind.SHIFT_DROP_ITEM.id();

    /** 主副手换手 */
    public static final String SWAP_ITEMS = CoreTriggerKind.SWAP_ITEMS.id();

    /** Shift + 主副手换手 */
    public static final String SHIFT_SWAP_ITEMS = CoreTriggerKind.SHIFT_SWAP_ITEMS.id();

    /** 登录 */
    public static final String LOGIN = CoreTriggerKind.LOGIN.id();

    /** 潜行 */
    public static final String SNEAK = CoreTriggerKind.SNEAK.id();

    /** 传送 */
    public static final String TELEPORT = CoreTriggerKind.TELEPORT.id();

    /** 周期计时 */
    public static final String TIMER = CoreTriggerKind.TIMER.id();

    /** 连击 */
    public static final String COMBO_ATTACK = CoreTriggerKind.COMBO_ATTACK.id();

    /** 吃物品 */
    public static final String CONSUME = CoreTriggerKind.CONSUME.id();

    private TriggerIds() {
    }
}
