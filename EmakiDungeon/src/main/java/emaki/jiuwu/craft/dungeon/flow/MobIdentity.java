package emaki.jiuwu.craft.dungeon.flow;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import com.magmaguy.elitemobs.entitytracker.EntityTracker;
import com.magmaguy.elitemobs.mobconstructor.custombosses.CustomBossEntity;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.item.api.EmakiItemApi;
import emaki.jiuwu.craft.mobs.api.EmakiMobsApi;
import io.lumine.mythic.bukkit.MythicBukkit;
import net.citizensnpcs.api.CitizensAPI;

public final class MobIdentity {

    public static final String SOURCE_VANILLA = "vanilla";
    public static final String SOURCE_EMAKIMOBS = "emakimobs";
    public static final String SOURCE_MYTHICMOBS = "mythicmobs";
    public static final String SOURCE_CITIZENS = "citizens";
    public static final String SOURCE_ELITEMOBS = "elitemobs";

    public static final String PREFIX_EMAKIMOBS = "emakimobs:";
    public static final String PREFIX_MYTHICMOBS = "mythicmobs:";
    public static final String PREFIX_CITIZENS = "citizens:";
    public static final String PREFIX_ELITEMOBS = "elitemobs:";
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
        return prefixOf(source) + bareId;
    }

    public static String prefixOf(String source) {
        return switch (source == null ? "" : source) {
            case SOURCE_EMAKIMOBS -> PREFIX_EMAKIMOBS;
            case SOURCE_MYTHICMOBS -> PREFIX_MYTHICMOBS;
            case SOURCE_CITIZENS -> PREFIX_CITIZENS;
            case SOURCE_ELITEMOBS -> PREFIX_ELITEMOBS;
            default -> PREFIX_VANILLA;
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

    public static String eliteMobsName(Entity entity) {
        return entity == null ? null : EliteMobsCalls.name(entity);
    }

    public static String citizensName(Entity entity) {
        return entity == null ? null : CitizensCalls.name(entity);
    }

    public static String citizensMobId(Entity entity) {
        String name = citizensName(entity);
        return name == null ? null : PREFIX_CITIZENS + entityTypeLower(entity) + ":" + name;
    }

    public static boolean managed(LivingEntity entity) {
        return emakiMobsId(entity) != null
                || mythicInternalName(entity == null ? null : entity.getUniqueId()) != null
                || eliteMobsName(entity) != null
                || citizensName(entity) != null;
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
        if (mythicName != null) {
            return PREFIX_MYTHICMOBS + mythicName;
        }
        String eliteName = eliteMobsName(killer);
        if (eliteName != null) {
            return PREFIX_ELITEMOBS + eliteName;
        }
        String citizensId = citizensMobId(killer);
        return citizensId == null ? "" : citizensId;
    }

    public static String killerSource(LivingEntity killer) {
        if (killer == null) {
            return "";
        }
        if (emakiMobsId(killer) != null) {
            return SOURCE_EMAKIMOBS;
        }
        if (mythicInternalName(killer.getUniqueId()) != null) {
            return SOURCE_MYTHICMOBS;
        }
        if (eliteMobsName(killer) != null) {
            return SOURCE_ELITEMOBS;
        }
        return citizensName(killer) != null ? SOURCE_CITIZENS : SOURCE_VANILLA;
    }

    public static String dropId(ItemStack stack) {
        if (stack == null) {
            return "";
        }
        String identified = ItemCalls.identify(stack);
        return identified == null ? stack.getType().name() : identified;
    }

    public static String mobIdOf(LivingEntity entity) {
        if (entity == null) {
            return "";
        }
        return managed(entity) ? killerMobId(entity) : vanillaMobId(entity);
    }

    public static String sourceOf(String mobId) {
        if (mobId == null) {
            return SOURCE_VANILLA;
        }
        int separator = mobId.indexOf(':');
        if (separator <= 0) {
            return SOURCE_VANILLA;
        }
        String prefix = mobId.substring(0, separator);
        return switch (prefix) {
            case SOURCE_EMAKIMOBS, SOURCE_MYTHICMOBS, SOURCE_CITIZENS, SOURCE_ELITEMOBS -> prefix;
            default -> SOURCE_VANILLA;
        };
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

    static final class EliteMobsCalls {

        private static String name(Entity entity) {
            try {
                if (!Bukkit.getPluginManager().isPluginEnabled("EliteMobs")) {
                    return null;
                }
                var elite = EntityTracker.getEliteMobEntity(entity);
                if (elite == null) {
                    return null;
                }
                if (elite instanceof CustomBossEntity boss) {
                    try {
                        Object fields = boss.getClass().getMethod("getCustomBossesConfigFields").invoke(boss);
                        if (fields != null) {
                            Object filename = fields.getClass().getMethod("getFilename").invoke(fields);
                            if (filename instanceof String value && !value.isEmpty()) {
                                return value;
                            }
                        }
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                    }
                }
                String name = MiniMessages.plainText(elite.getName());
                return name.isEmpty() ? null : name;
            } catch (Throwable throwable) {
                return null;
            }
        }
    }

    static final class CitizensCalls {

        private static String name(Entity entity) {
            try {
                if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
                    return null;
                }
                var registry = CitizensAPI.getNPCRegistry();
                if (registry == null || !registry.isNPC(entity)) {
                    return null;
                }
                var npc = registry.getNPC(entity);
                if (npc == null) {
                    return null;
                }
                String name = npc.getName();
                return name == null || name.isEmpty() ? null : name;
            } catch (Throwable throwable) {
                return null;
            }
        }
    }
}
