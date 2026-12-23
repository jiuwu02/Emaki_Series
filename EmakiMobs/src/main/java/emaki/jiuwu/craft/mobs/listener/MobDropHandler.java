package emaki.jiuwu.craft.mobs.listener;

import emaki.jiuwu.craft.corelib.api.random.WeightedPool;
import emaki.jiuwu.craft.item.api.EmakiItemApi;
import emaki.jiuwu.craft.mobs.api.event.EmakiMobDeathEvent;
import emaki.jiuwu.craft.mobs.api.event.EmakiMobLootExtractEvent;
import emaki.jiuwu.craft.mobs.api.loot.LootRoll;
import emaki.jiuwu.craft.mobs.loader.MobSpec;
import emaki.jiuwu.craft.mobs.loot.LootEntryDefinition;
import emaki.jiuwu.craft.mobs.loot.LootFunctionDefinition;
import emaki.jiuwu.craft.mobs.loot.LootPoolDefinition;
import emaki.jiuwu.craft.mobs.loot.LootTableDefinition;
import emaki.jiuwu.craft.mobs.service.MobIdentifier;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.mobs.log.MobsLogTag;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.logging.Level;

public final class MobDropHandler implements Listener {

    private final MobIdentifier mobIdentifier;
    private final Supplier<Map<String, MobSpec>> mobRegistry;
    private final Supplier<Map<String, LootTableDefinition>> lootRegistry;
    private final Logger logger;
    private volatile boolean emakiItemAbsent = false;
    private volatile Map<String, List<PreparedPool>> preparedTables = Map.of();

    public MobDropHandler(MobIdentifier mobIdentifier,
                          Supplier<Map<String, MobSpec>> mobRegistry,
                          Supplier<Map<String, LootTableDefinition>> lootRegistry,
                          Logger logger) {
        this.mobIdentifier = mobIdentifier;
        this.mobRegistry = mobRegistry;
        this.lootRegistry = lootRegistry;
        this.logger = logger;
    }

    public void reload() {
        Map<String, List<PreparedPool>> prepared = new HashMap<>();
        for (Map.Entry<String, LootTableDefinition> table : lootRegistry.get().entrySet()) {
            List<PreparedPool> pools = new ArrayList<>();
            for (LootPoolDefinition pool : table.getValue().pools()) {
                WeightedPool<LootEntryDefinition> weighted = new WeightedPool<>();
                for (LootEntryDefinition entry : pool.entries()) {
                    weighted.add(entry, entry.weight());
                }
                pools.add(new PreparedPool(resolveRolls(pool.rolls()), weighted));
            }
            prepared.put(table.getKey(), List.copyOf(pools));
        }
        preparedTables = Map.copyOf(prepared);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) {
            return;
        }
        String mobId = mobIdentifier.readId(entity);
        if (mobId == null) {
            return;
        }
        MobSpec spec = mobRegistry.get().get(mobId);
        if (spec == null) {
            return;
        }
        if (spec.experience() > 0) {
            event.setDroppedExp(spec.experience());
        }
        List<PreparedPool> pools = preparedTables.get(mobId);
        if (pools != null) {
            event.getDrops().clear();
            int lootingLevel = getLootingLevel(event.getEntity().getKiller());
            List<LootRoll> rolls = new ArrayList<>();
            for (PreparedPool pool : pools) {
                collectPool(pool, lootingLevel, rolls);
            }
            if (!rolls.isEmpty()) {
                Bukkit.getPluginManager().callEvent(new EmakiMobLootExtractEvent(entity, mobId,
                        event.getEntity().getKiller(), rolls));
            }
            for (LootRoll roll : rolls) {
                ItemStack item = roll.getItem();
                if (roll.getAmount() <= 0 || item == null || item.getType() == Material.AIR) {
                    continue;
                }
                double chance = Math.min(1.0D, Math.max(0.0D, roll.getChance()));
                if (chance < 1.0 && ThreadLocalRandom.current().nextDouble() >= chance) {
                    continue;
                }
                item.setAmount(Math.min(roll.getAmount(), item.getMaxStackSize()));
                event.getDrops().add(item);
            }
        }
        Bukkit.getPluginManager().callEvent(
                new EmakiMobDeathEvent(entity, mobId, event.getEntity().getKiller()));
    }

    private void collectPool(PreparedPool pool, int lootingLevel, List<LootRoll> rolls) {
        for (int i = 0; i < pool.rolls(); i++) {
            pool.entries().roll().ifPresent(entry -> collectRoll(entry, lootingLevel, rolls));
        }
    }

    private void collectRoll(LootEntryDefinition entry, int lootingLevel, List<LootRoll> rolls) {
        int count = resolveCount(entry, lootingLevel);
        if (count <= 0) {
            return;
        }
        ItemStack item = resolveItem(entry);
        if (item == null || item.getType() == Material.AIR) {
            return;
        }
        rolls.add(new LootRoll(item, count, entry.chance()));
    }

    private ItemStack resolveItem(LootEntryDefinition entry) {
        if (entry.emakiItem() != null) {
            ItemStack result = resolveEmakiItem(entry.emakiItem());
            if (result != null) {
                return result;
            }
        }
        if (entry.item() != null) {
            Material material = Material.matchMaterial(entry.item());
            if (material != null && material != Material.AIR) {
                return new ItemStack(material);
            }
        }
        return null;
    }

    private ItemStack resolveEmakiItem(String itemId) {
        if (emakiItemAbsent) {
            return null;
        }
        try {
            var status = EmakiItemApi.status();
            if (!status.ready()) {
                return null;
            }
            return EmakiItemApi.operations().create(itemId, 1).orElse(null);
        } catch (NoClassDefFoundError e) {
            emakiItemAbsent = true;
            LogTags.send(logger, MobsLogTag.LOOT, Level.FINE, "loot.emaki_item_api_unavailable");
            return null;
        }
    }

    private int resolveCount(LootEntryDefinition entry, int lootingLevel) {
        int base = 1;
        int lootingBonus = 0;
        for (LootFunctionDefinition func : entry.functions()) {
            if ("set_count".equals(func.type()) && func.count() != null) {
                int min = func.count().min();
                int max = func.count().max();
                base = max > min ? ThreadLocalRandom.current().nextInt(min, max + 1) : min;
            } else if ("looting_enchant".equals(func.type()) && func.count() != null && lootingLevel > 0) {
                int maxBonus = func.count().max() * lootingLevel;
                lootingBonus = maxBonus > 0 ? ThreadLocalRandom.current().nextInt(maxBonus + 1) : 0;
            }
        }
        return base + lootingBonus;
    }

    private int resolveRolls(Object rolls) {
        if (rolls instanceof Number num) {
            return Math.max(1, num.intValue());
        }
        if (rolls instanceof String s) {
            try {
                return Math.max(1, Integer.parseInt(s));
            } catch (NumberFormatException e) {
                LogTags.send(logger, MobsLogTag.LOOT, Level.FINEST, "loot.invalid_rolls_value", Map.of("value", s));
            }
        }
        return 1;
    }

    private int getLootingLevel(Player killer) {
        if (killer == null) {
            return 0;
        }
        ItemStack weapon = killer.getInventory().getItemInMainHand();
        return weapon.getEnchantmentLevel(Enchantment.LOOTING);
    }

    private record PreparedPool(int rolls, WeightedPool<LootEntryDefinition> entries) {
    }
}
