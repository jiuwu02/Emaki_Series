package emaki.jiuwu.craft.dungeon.random.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

public final class RandomConfig {

    public record RoomCount(int base, int min, int max, int growthPerPlayer) {
    }

    public record MandatoryRule(String tag, int minCount, int maxCount, String placementRule, int percentile) {
    }

    public record RoomType(String typeId, Integer weight, int minCount, int maxCount) {
    }

    /** 走廊模板登记项, 与 RoomType 同构; 走廊按权重抽样, 支持多个模板共存。 */
    public record CorridorType(String typeId, Integer weight) {
    }

    /**
     * 走廊规则。
     *
     * <p>走廊几何完全由走廊模板自身的两扇门局部坐标差决定, 因此不再有 length-min /
     * length-max / max-turns 这类长度参数: 房间间距是模板几何的推论, 不是自由参数。
     * 截面宽高同样不由配置声明, 一律跟随所用门锚点的实测宽高。
     */
    public record Corridor(String linkMode, String templateRef, int maxHeightDiff, String overlapPolicy,
            String floorBlock, int tileGap, boolean multiDoor) {

        public static final String LINK_FORCE = "force";
        public static final String LINK_DEFAULT = "default";
        public static final String LINK_OFF = "off";

        /**
         * 单个结构最多允许多少个门被连接。
         *
         * <p>{@code multiDoor=true} 时按模板门数放开 (3 门房间可以三门全接);
         * {@code false} 时一律只允许 2 个门被连接, 第三个门要接就判定该路线非法并回退。
         */
        public int maxDoorsPerStructure() {
            return multiDoor ? Integer.MAX_VALUE : 2;
        }

        /** 房间之间是否允许贴边直连。force 只走走廊, off 只走直连。 */
        public boolean directAllowed() {
            return !LINK_FORCE.equals(linkMode);
        }

        /** 房间之间是否允许走廊连接。off 关闭走廊。 */
        public boolean corridorEnabled() {
            return !LINK_OFF.equals(linkMode);
        }
    }

    public record Orientation(boolean rotatable, String mirrorAxis) {
    }

    /**
     * 拓扑形状策略。
     *
     * @param style           恒为 constraint, 旧值 branch/chain/mixed 在加载期归一化为此值
     * @param chainChance     已弃用, 保留仅为维持配置指纹稳定
     * @param maxLoopsPercent 环路数上限占房量的百分比; 0 关闭环路
     */
    public record Topology(String style, int chainChance, int maxLoopsPercent) {

        public static final String CONSTRAINT = "constraint";

        public boolean constraintDriven() {
            return CONSTRAINT.equals(style);
        }
    }

    /**
     * 空间生成规则。
     *
     * <p>楼层概念已彻底移除: 楼层不再由配置声明, 而是由门锚点在结构内的 Y 轴位置经空间
     * 计算推导出来。竖向连接由门的 vertical-delta 声明驱动, 不再有 floor-count /
     * floor-spacing / floor-max-slope / mode 这些楼层参数。
     */
    public record Spatial(boolean templateConnections, boolean proceduralConnections, int loopChance,
            int verticalChance, int horizontalMargin, int verticalMargin, int maxSearchStates) {
    }

    public record TreasureMap(boolean enabled, String granularity, int pixelsPerRoom,
            int updateIntervalTicks, boolean showUnexploredOutline, boolean floorMarkers,
            Map<String, String> targetIcons) {
    }

    public record SeedPolicy(String source, long fixedValue) {
    }

    public record WorldPolicy(String type, int prewarmRadiusChunks, int simulationDistance) {
    }

    public record EditorPolicy(long maxTemplateBytes, boolean allowEntityCapture, String overwritePolicy) {
    }

    /**
     * 生成期资源上限。
     *
     * <p>这些是全服性能预算, 已上提到插件级 config.yml 的 limits 段, 不再随副本下放。
     * build-budget-ticks 与 max-layout-backtracks 在 Java 侧无任何引用, 属死配置, 已删除。
     */
    public record Limits(int blocksPerTick, int computeBudgetMs, long maxTemplateBlocks,
            int concurrentInstances) {

        public static Limits of(int blocksPerTick, int computeBudgetMs, long maxTemplateBlocks,
                int concurrentInstances) {
            return new Limits(blocksPerTick, computeBudgetMs, maxTemplateBlocks, concurrentInstances);
        }

        /** 全局默认值; 插件 config.yml 缺段时使用。 */
        public static Limits defaults() {
            return new Limits(8192, 500, 2_000_000L, 4);
        }
    }

    public record Loaded(RandomConfig config, List<String> errors) {

        public boolean valid() {
            return errors.isEmpty();
        }
    }

    public final RoomCount roomCount;
    public final Map<String, MandatoryRule> mandatory;
    public final Map<String, RoomType> roomTypes;
    public final Map<String, CorridorType> corridorTypes;
    /** 逐模板的多门连接上限; 未登记的模板用 corridor.multi-door 全局开关。 */
    public final Map<String, Integer> multiDoors;
    public final Corridor corridor;
    public final Orientation orientation;
    public final Topology topology;
    public final Spatial spatial;
    public final TreasureMap treasureMap;
    public final SeedPolicy seed;
    public final WorldPolicy world;
    public final EditorPolicy editor;
    /** 生成期资源上限; 由插件级 config.yml 注入, 未注入时为默认值。 */
    private volatile Limits limits;
    public final String canonical;
    public final String configHash;

    private RandomConfig(RoomCount roomCount, Map<String, MandatoryRule> mandatory,
            Map<String, RoomType> roomTypes, Map<String, CorridorType> corridorTypes,
            Map<String, Integer> multiDoors,
            Corridor corridor, Orientation orientation,
            Topology topology, Spatial spatial, TreasureMap treasureMap, SeedPolicy seed, WorldPolicy world,
            EditorPolicy editor, String canonical) {
        this.roomCount = roomCount;
        this.mandatory = mandatory;
        this.roomTypes = roomTypes;
        this.corridorTypes = corridorTypes;
        this.multiDoors = multiDoors;
        this.corridor = corridor;
        this.orientation = orientation;
        this.topology = topology;
        this.spatial = spatial;
        this.treasureMap = treasureMap;
        this.seed = seed;
        this.world = world;
        this.editor = editor;
        this.limits = Limits.defaults();
        this.canonical = canonical;
        this.configHash = emaki.jiuwu.craft.dungeon.random.gen.Seeds.configHash(canonical);
    }

    public static final String[] ICON_KEYS = {"star", "skull", "chest", "flag", "dot", "gate", "stairs", "ring"};

    /** 副本世界 config.yml 中承载随机生成参数的段名。 */
    public static final String SECTION = "random";

    /**
     * 从**副本世界** config.yml 解析随机生成配置。
     *
     * <p>该段随副本下放, 每个副本独立配置, 不再从插件顶层 config.yml 读取。
     */
    public static Loaded parse(YamlSection root) {
        List<String> errors = new ArrayList<>();
        if (root == null || root.isEmpty()) {
            errors.add("root: 配置为空");
            return new Loaded(null, errors);
        }
        YamlSection section = root.getSection(SECTION);
        if (section == null || section.isEmpty()) {
            errors.add(SECTION + ": 配置段缺失");
            return new Loaded(null, errors);
        }
        RoomCount roomCount = parseRoomCount(section, errors);
        Map<String, MandatoryRule> mandatory = parseMandatory(section, errors);
        Map<String, RoomType> roomTypes = parseRoomTypes(section, errors);
        Map<String, CorridorType> corridorTypes = parseCorridorTypes(section, errors);
        Map<String, Integer> multiDoors = parseMultiDoors(section, errors);
        Corridor corridor = parseCorridor(section, errors);
        Orientation orientation = parseOrientation(section, errors);
        Topology topology = parseTopology(section, errors);
        Spatial spatial = parseSpatial(section, errors);
        TreasureMap treasureMap = parseTreasureMap(section, errors);
        SeedPolicy seed = parseSeed(section, errors);
        WorldPolicy world = parseWorld(section, errors);
        EditorPolicy editor = parseEditor(section, errors);
        if (roomCount != null && treasureMap != null && mandatory != null) {
            int mandatoryTotal = 0;
            for (MandatoryRule rule : mandatory.values()) {
                mandatoryTotal += Math.max(1, rule.minCount());
            }
            if (roomCount.min() < mandatoryTotal + 3) {
                errors.add("room-count.min: 必须不小于全部必选规则 min-count 之和加 3, 当前 " + roomCount.min());
            }
            if (treasureMap.enabled() && "room".equals(treasureMap.granularity()) && roomCount.max() > 64) {
                errors.add("room-count.max: 藏宝图启用且 granularity=room 时必须不大于 64, 当前 " + roomCount.max());
            }
        }
        if (!errors.isEmpty()) {
            return new Loaded(null, errors);
        }
        return new Loaded(new RandomConfig(roomCount, mandatory, roomTypes, corridorTypes, multiDoors,
                corridor, orientation, topology, spatial, treasureMap, seed, world, editor,
                canonicalSection(section)), errors);
    }

    private static RoomCount parseRoomCount(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("room-count");
        if (node == null) {
            errors.add("room-count: 缺失");
            return null;
        }
        int base = node.getInt("base", 12);
        int min = node.getInt("min", 8);
        int max = node.getInt("max", 40);
        int growth = node.getInt("growth-per-player", 2);
        if (base <= 0 || min <= 0 || max <= 0 || min > max || base < min || base > max) {
            errors.add("room-count: base/min/max 区间非法");
            return null;
        }
        return new RoomCount(base, min, max, growth);
    }

    private static Map<String, MandatoryRule> parseMandatory(YamlSection section, List<String> errors) {
        Map<String, MandatoryRule> rules = new LinkedHashMap<>();
        YamlSection node = section.getSection("mandatory");
        if (node == null) {
            return rules;
        }
        for (String tag : node.getKeys(false)) {
            YamlSection rule = node.getSection(tag);
            if (rule == null) {
                continue;
            }
            int minCount = rule.getInt("min-count", 1);
            int maxCount = rule.getInt("max-count", 0);
            String placement = rule.getString("placement-rule", "root").toLowerCase(Locale.ROOT);
            int percentile = rule.getInt("percentile", 50);
            if (minCount < 1) {
                errors.add("mandatory." + tag + ".min-count: 必须至少为 1");
            }
            if (maxCount != 0 && maxCount < minCount) {
                errors.add("mandatory." + tag + ".max-count: 不得小于 min-count");
            }
            if (!"root".equals(placement) && !"deepest".equals(placement) && !"branch-percentile".equals(placement)) {
                errors.add("mandatory." + tag + ".placement-rule: 非法值 " + placement);
            }
            if (percentile < 50 || percentile > 70) {
                errors.add("mandatory." + tag + ".percentile: 必须落在 50-70");
            }
            rules.put(tag, new MandatoryRule(tag, minCount, maxCount, placement, percentile));
        }
        return rules;
    }

    private static Map<String, RoomType> parseRoomTypes(YamlSection section, List<String> errors) {
        Map<String, RoomType> types = new LinkedHashMap<>();
        YamlSection node = section.getSection("room-types");
        if (node == null) {
            errors.add("room-types: 缺失或为空");
            return types;
        }
        for (String typeId : node.getKeys(false)) {
            YamlSection entry = node.getSection(typeId);
            if (entry == null) {
                continue;
            }
            Integer weight = entry.contains("weight") ? entry.getInt("weight", 1) : null;
            int minCount = entry.getInt("min-count", 0);
            int maxCount = entry.getInt("max-count", 0);
            if (weight != null && weight < 0) {
                errors.add("room-types." + typeId + ".weight: 不得为负");
            }
            if (minCount < 0 || (maxCount != 0 && maxCount < minCount)) {
                errors.add("room-types." + typeId + ".min-count/max-count: 区间非法");
            }
            types.put(typeId, new RoomType(typeId, weight, minCount, maxCount));
        }
        return types;
    }

    /**
     * 走廊模板登记。缺省为空表示不显式登记, 此时走廊模板按其自带 weight 参与抽样。
     */
    private static Map<String, CorridorType> parseCorridorTypes(YamlSection section, List<String> errors) {
        Map<String, CorridorType> types = new LinkedHashMap<>();
        YamlSection node = section.getSection("corridor-types");
        if (node == null) {
            return types;
        }
        for (String typeId : node.getKeys(false)) {
            YamlSection entry = node.getSection(typeId);
            if (entry == null) {
                continue;
            }
            Integer weight = entry.contains("weight") ? entry.getInt("weight", 1) : null;
            if (weight != null && weight < 0) {
                errors.add("corridor-types." + typeId + ".weight: 不得为负");
            }
            types.put(typeId, new CorridorType(typeId, weight));
        }
        return types;
    }

    private static Topology parseTopology(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("topology");
        String raw = node == null ? Topology.CONSTRAINT
                : node.getString("style", Topology.CONSTRAINT).toLowerCase(Locale.ROOT);
        if (!Topology.CONSTRAINT.equals(raw) && !"branch".equals(raw)
                && !"chain".equals(raw) && !"mixed".equals(raw)) {
            errors.add("topology.style: 非法值 " + raw);
        }
        String style = Topology.CONSTRAINT;
        int chainChance = node == null ? 50 : node.getInt("chain-chance", 50);
        if (chainChance < 0 || chainChance > 100) {
            errors.add("topology.chain-chance: 必须落在 0-100, 当前 " + chainChance);
        }
        int maxLoopsPercent = node == null ? 15 : node.getInt("max-loops-percent", 15);
        if (maxLoopsPercent < 0 || maxLoopsPercent > 100) {
            errors.add("topology.max-loops-percent: 必须落在 0-100, 当前 " + maxLoopsPercent);
        }
        return new Topology(style, chainChance, maxLoopsPercent);
    }

    private static Spatial parseSpatial(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("spatial");
        int loopChance = node == null ? 20 : node.getInt("loop-chance", 20);
        int verticalChance = node == null ? 30 : node.getInt("vertical-chance", 30);
        int horizontalMargin = node == null ? 1 : node.getInt("horizontal-margin", 1);
        int verticalMargin = node == null ? 1 : node.getInt("vertical-margin", 1);
        int maxSearchStates = node == null ? 50000 : node.getInt("max-search-states", 50000);
        if (loopChance < 0 || loopChance > 100 || verticalChance < 0 || verticalChance > 100) {
            errors.add("spatial.loop-chance/vertical-chance: 必须落在 0-100");
        }
        if (horizontalMargin < 0 || horizontalMargin > 32 || verticalMargin < 0 || verticalMargin > 32) {
            errors.add("spatial.horizontal-margin/vertical-margin: 必须落在 0-32");
        }
        if (maxSearchStates < 1 || maxSearchStates > 1000000) {
            errors.add("spatial.max-search-states: 必须落在 1-1000000");
        }
        return new Spatial(
                node == null || node.getBoolean("template-connections", true),
                node == null || node.getBoolean("procedural-connections", true),
                loopChance, verticalChance, horizontalMargin, verticalMargin, maxSearchStates);
    }

    /** 逐模板的多门连接上限: 结构 id -> 允许被连接的门数。 */
    private static Map<String, Integer> parseMultiDoors(YamlSection section, List<String> errors) {
        Map<String, Integer> result = new LinkedHashMap<>();
        YamlSection node = section.getSection("multi-doors");
        if (node == null) {
            return result;
        }
        for (String typeId : node.getKeys(false)) {
            YamlSection rule = node.getSection(typeId);
            if (rule == null) {
                continue;
            }
            int max = rule.getInt("max-connected-doors", 2);
            if (max < 1) {
                errors.add("multi-doors." + typeId + ".max-connected-doors: 必须 >= 1");
            }
            result.put(typeId, max);
        }
        return result;
    }

    private static Corridor parseCorridor(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("corridor");
        String linkMode = node == null ? "default" : node.getString("link-mode", "default").toLowerCase(Locale.ROOT);
        if (!"force".equals(linkMode) && !"default".equals(linkMode) && !"off".equals(linkMode)) {
            errors.add("corridor.link-mode: 非法值 " + linkMode);
        }
        int maxHeightDiff = node == null ? 8 : node.getInt("max-height-diff", 8);
        boolean multiDoor = node == null || node.getBoolean("multi-door", true);
        String overlapPolicy = node == null ? "reject" : node.getString("overlap-policy", "reject").toLowerCase(Locale.ROOT);
        if (maxHeightDiff < 0 || maxHeightDiff > 8) {
            errors.add("corridor.max-height-diff: 必须落在 0-8");
        }
        if (!"reject".equals(overlapPolicy)) {
            errors.add("corridor.overlap-policy: 唯一合法值 reject");
        }
        int slope = node == null ? 1 : node.getInt("slope", 1);
        if (slope != 1) {
            errors.add("corridor.slope: 固定 1:1, 仅接受 1");
        }
        String floorBlock = node == null ? "stone" : node.getString("floor-block", "stone");
        int tileGap = node == null ? 0 : node.getInt("tile-gap", 0);
        if (tileGap < 0 || tileGap > 8) {
            errors.add("corridor.tile-gap: 必须落在 0-8");
        }
        return new Corridor(linkMode, node == null ? "" : node.getString("template-ref", ""),
                maxHeightDiff, overlapPolicy, floorBlock, tileGap, multiDoor);
    }

    private static Orientation parseOrientation(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("orientation");
        boolean rotatable = node == null || node.getBoolean("rotatable", true);
        if (node != null && node.contains("rotations")) {
            errors.add("orientation.rotations: 已下线, 请改用 orientation.rotatable");
        }
        String mirrorAxis = node == null ? "none" : node.getString("mirror-axis", "none").toLowerCase(Locale.ROOT);
        if (!"none".equals(mirrorAxis) && !"x".equals(mirrorAxis)) {
            errors.add("orientation.mirror-axis: 仅支持 none 或 x");
        }
        return new Orientation(rotatable, mirrorAxis);
    }

    private static TreasureMap parseTreasureMap(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("treasure-map");
        boolean enabled = node == null || node.getBoolean("enabled", true);
        String granularity = node == null ? "room" : node.getString("granularity", "room").toLowerCase(Locale.ROOT);
        if (!"room".equals(granularity)) {
            errors.add("treasure-map.granularity: 唯一合法值 room");
        }
        int pixelsPerRoom = node == null ? 2 : node.getInt("pixels-per-room", 2);
        if (pixelsPerRoom != 2) {
            errors.add("treasure-map.pixels-per-room: 固定值 2");
        }
        int interval = node == null ? 5 : node.getInt("update-interval-ticks", 5);
        if (interval < 1) {
            errors.add("treasure-map.update-interval-ticks: 必须至少为 1");
        }
        boolean outline = node == null || node.getBoolean("show-unexplored-outline", true);
        boolean floorMarkers = node == null || node.getBoolean("floor-markers", true);
        Map<String, String> icons = new LinkedHashMap<>();
        if (node != null) {
            YamlSection iconNode = node.getSection("target-icons");
            if (iconNode != null) {
                for (String tag : iconNode.getKeys(false)) {
                    String iconKey = iconNode.getString(tag, "").toLowerCase(Locale.ROOT);
                    if (!java.util.Arrays.asList(ICON_KEYS).contains(iconKey)) {
                        errors.add("treasure-map.target-icons." + tag + ": 未知图标键 " + iconKey);
                    }
                    icons.put(tag, iconKey);
                }
            }
        }
        return new TreasureMap(enabled, granularity, pixelsPerRoom, interval, outline, floorMarkers, Map.copyOf(icons));
    }

    private static SeedPolicy parseSeed(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("seed");
        String source = node == null ? "auto" : node.getString("source", "auto").toLowerCase(Locale.ROOT);
        if (!"auto".equals(source) && !"fixed".equals(source) && !"replay".equals(source)) {
            errors.add("seed.source: 非法值 " + source);
        }
        Object fixedRaw = node == null ? null : node.get("fixed-value");
        long fixedValue = fixedRaw instanceof Number number ? number.longValue() : 0L;
        if (node != null && node.contains("persist-config-fingerprint")
                && !node.getBoolean("persist-config-fingerprint", true)) {
            errors.add("seed.persist-config-fingerprint: 固定 true, 不可关闭");
        }
        return new SeedPolicy(source, fixedValue);
    }

    private static WorldPolicy parseWorld(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("world");
        String type = node == null ? "air" : node.getString("type", "air").toLowerCase(Locale.ROOT);
        if (!"air".equals(type) && !"normal".equals(type) && !"nether".equals(type) && !"end".equals(type)) {
            errors.add("world.type: 合法值 air/normal/nether/end");
        }
        int prewarm = node == null ? 2 : node.getInt("prewarm-radius-chunks", 2);
        int simulation = node == null ? 6 : node.getInt("simulation-distance", 6);
        return new WorldPolicy(type, Math.max(0, prewarm), Math.max(1, simulation));
    }

    private static EditorPolicy parseEditor(YamlSection section, List<String> errors) {
        YamlSection node = section.getSection("editor");
        long maxBytes = node == null ? 4194304L : node.getDouble("max-template-bytes", 4194304.0D).longValue();
        boolean allowEntity = node != null && node.getBoolean("allow-entity-capture", false);
        String overwrite = node == null ? "reject" : node.getString("overwrite-policy", "reject").toLowerCase(Locale.ROOT);
        if (!"reject".equals(overwrite) && !"confirm".equals(overwrite)) {
            errors.add("editor.overwrite-policy: 非法值 " + overwrite);
        }
        return new EditorPolicy(maxBytes, allowEntity, overwrite);
    }

    public Limits limits() {
        return limits;
    }

    /** 由插件级 config.yml 注入全服资源上限。 */
    public void bindLimits(Limits value) {
        if (value != null) {
            this.limits = value;
        }
    }

    public int roomCountFor(int players) {
        int p = Math.max(1, players);
        int value = roomCount.base() + (int) Math.round((p - 1) * (double) roomCount.growthPerPlayer());
        return Math.max(roomCount.min(), Math.min(roomCount.max(), value));
    }

    private static String canonicalSection(YamlSection section) {
        StringBuilder builder = new StringBuilder("random-config/v2\n");
        for (String key : new java.util.TreeSet<>(section.getKeys(true))) {
            Object value = section.get(key);
            if (!(value instanceof YamlSection)) {
                builder.append(key).append('=');
                emaki.jiuwu.craft.dungeon.random.gen.GenerationFingerprint.write(builder, value);
                builder.append(';');
            }
        }
        return builder.toString();
    }
}
