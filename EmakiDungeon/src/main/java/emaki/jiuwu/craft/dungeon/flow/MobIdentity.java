package emaki.jiuwu.craft.dungeon.flow;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.item.api.EmakiItemApi;
import emaki.jiuwu.craft.mobs.api.EmakiMobsApi;
import io.lumine.mythic.bukkit.MythicBukkit;

public final class MobIdentity {

    public static final String SOURCE_VANILLA = "vanilla";
    public static final String SOURCE_EMAKIMOBS = "emakimobs";
    public static final String SOURCE_MYTHICMOBS = "mythicmobs";

    public static final String PREFIX_EMAKIMOBS = "emakimobs:";
    public static final String PREFIX_MYTHICMOBS = "mythicmobs:";
    public static final String PREFIX_VANILLA = "vanilla:";

    private MobIdentity() {
    }

    public static String entityType(Entity entity) {
        return entity == null ? "" : entity.getType().name();
    }

    public static String entityTypeLower(Entity entity) {
        return entityType(entity).toLowerCase(Locale.ROOT);
    }

    public static String vanillaMobId(Entity entity) {
        return PREFIX_VANILLA + entityTypeLower(entity);
    }

    public static String prefixed(String source, String bareId) {
        return switch (source == null ? "" : source) {
            case SOURCE_EMAKIMOBS -> PREFIX_EMAKIMOBS + bareId;
            case SOURCE_MYTHICMOBS -> PREFIX_MYTHICMOBS + bareId;
            default -> PREFIX_VANILLA + bareId;
        };
    }

    public static String displayName(Entity entity) {
        if (entity == null) {
            return "";
        }
        String custom = MiniMessages.plain(entity.customName());
        return custom.isEmpty() ? entityTypeLower(entity) : custom;
    }

    public static String emakiMobsId(LivingEntity entity) {
        return entity == null ? null : MobsCalls.identify(entity);
    }

    public static String mythicInternalName(UUID entityId) {
        return entityId == null ? null : MythicCalls.internalName(entityId);
    }

    public static boolean managed(LivingEntity entity) {
        return emakiMobsId(entity) != null
                || mythicInternalName(entity == null ? null : entity.getUniqueId()) != null;
    }

    public static String killerMobId(LivingEntity killer) {
        if (killer == null) {
            return "";
        }
        String mobsId = emakiMobsId(killer);
        if (mobsId != null) {
            return PREFIX_EMAKIMOBS + mobsId;
        }
        String mythicName = mythicInternalName(killer.getUniqueId());
        return mythicName == null ? "" : PREFIX_MYTHICMOBS + mythicName;
    }

    public static String killerSource(LivingEntity killer) {
        if (killer == null) {
            return "";
        }
        if (emakiMobsId(killer) != null) {
            return SOURCE_EMAKIMOBS;
        }
        return mythicInternalName(killer.getUniqueId()) != null ? SOURCE_MYTHICMOBS : SOURCE_VANILLA;
    }

    public static String dropId(ItemStack stack) {
        if (stack == null) {
            return "";
        }
        String identified = ItemCalls.identify(stack);
        return identified == null ? stack.getType().name() : identified;
    }

    static final class MobsCalls {

        private static String identify(LivingEntity entity) {
            try {
                if (!Bukkit.getPluginManager().isPluginEnabled("EmakiMobs")) {
                    return null;
                }
                return EmakiMobsApi.catalog().identify(entity).orElse(null);
            } catch (Throwable throwable) {
                return null;
            }
        }
    }

    static final class MythicCalls {

        private static String internalName(UUID entityId) {
            try {
                Plugin plugin = Bukkit.getPluginManager().getPlugin("MythicMobs");
                if (plugin == null || !plugin.isEnabled()) {
                    return null;
                }
                var active = MythicBukkit.inst().getMobManager().getActiveMob(entityId).orElse(null);
                if (active == null || active.getType() == null) {
                    return null;
                }
                return active.getType().getInternalName();
            } catch (Throwable throwable) {
                return null;
            }
        }
    }

    static final class ItemCalls {

        private static String identify(ItemStack stack) {
            try {
                if (!Bukkit.getPluginManager().isPluginEnabled("EmakiItem")) {
                    return null;
                }
                return EmakiItemApi.catalog().identify(stack).optionalValue().orElse(null);
            } catch (Throwable throwable) {
                return null;
            }
        }
    }
}
