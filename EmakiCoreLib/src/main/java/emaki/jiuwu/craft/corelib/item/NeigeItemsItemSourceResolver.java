package emaki.jiuwu.craft.corelib.item;
import emaki.jiuwu.craft.corelib.api.item.AbstractManagedItemSourceProvider;
import emaki.jiuwu.craft.corelib.api.item.ManagedItemSourceProvider;
import emaki.jiuwu.craft.corelib.api.item.PluginAvailability;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.item.ItemTextBridge;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceKind;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import pers.neige.neigeitems.event.PluginReloadEvent;
import pers.neige.neigeitems.manager.ItemManager;

final class NeigeItemsItemSourceResolver
        extends AbstractManagedItemSourceProvider<NeigeItemsItemSourceResolver.DirectAccessor> {

    private static final String PLUGIN_NAME = "NeigeItems";

    NeigeItemsItemSourceResolver() {
        this(PluginAvailability.BUKKIT, new DirectAccessor());
    }

    NeigeItemsItemSourceResolver(PluginAvailability pluginAvailability, DirectAccessor accessor) {
        super(pluginAvailability, accessor == null ? new DirectAccessor() : accessor);
    }

    @Override
    public ItemSourceKind kind() {
        return ItemSourceKind.NEIGEITEMS;
    }

    @Override
    public Set<String> shorthandPrefixes() {
        return Set.of("neigeitems-", "ni-");
    }

    @Override
    public int priority() {
        return 102;
    }

    @Override
    public String providerPluginName() {
        return PLUGIN_NAME;
    }

    @Override
    protected String waitingDetail() {
        return "NeigeItems 物品尚未加载完成";
    }

    @Override
    public void registerLoadEventListener(JavaPlugin plugin, Consumer<ManagedItemSourceProvider> loadedHandler) {
        if (plugin == null || loadedHandler == null) {
            return;
        }
        plugin.getServer().getPluginManager().registerEvents(new NeigeItemsLoadListener(this, loadedHandler), plugin);
    }

    static final class DirectAccessor implements AbstractManagedItemSourceProvider.Accessor {

        private String failureReason = "";

        @Override
        public boolean ensureAvailable() {
            try {
                ItemManager.INSTANCE.getItems();
                failureReason = "";
                return true;
            } catch (RuntimeException | LinkageError exception) {
                failureReason = exception.getMessage() == null
                        ? exception.getClass().getSimpleName()
                        : exception.getMessage();
                return false;
            }
        }

        @Override
        public String failureReason() {
            return failureReason;
        }

        @Override
        public boolean detectLoaded() {
            try {
                Map<?, ?> items = ItemManager.INSTANCE.getItems();
                return items != null;
            } catch (RuntimeException | LinkageError exception) {
                failureReason = exception.getMessage() == null
                        ? exception.getClass().getSimpleName()
                        : exception.getMessage();
                return false;
            }
        }

        @Override
        public String identifyIdentifier(ItemStack itemStack) {
            try {
                return Texts.trim(ItemManager.INSTANCE.getItemId(itemStack));
            } catch (RuntimeException | LinkageError exception) {
                return "";
            }
        }

        @Override
        public ItemStack createItem(String identifier, int amount) {
            try {
                return Texts.isBlank(identifier) ? null : ItemManager.INSTANCE.getItemStack(identifier);
            } catch (RuntimeException | LinkageError exception) {
                return null;
            }
        }

        @Override
        public String displayName(String identifier) {
            try {
                if (Texts.isBlank(identifier) || ItemManager.INSTANCE.getItem(identifier) == null) {
                    return null;
                }
                ItemStack itemStack = ItemManager.INSTANCE.getItemStack(identifier);
                return itemStack == null || itemStack.getType().isAir() ? null : ItemTextBridge.effectiveNameText(itemStack);
            } catch (RuntimeException | LinkageError exception) {
                return null;
            }
        }

        @Override
        public void reset() {
            failureReason = "";
        }
    }

    private static final class NeigeItemsLoadListener implements Listener {

        private final ManagedItemSourceProvider resolver;
        private final Consumer<ManagedItemSourceProvider> loadedHandler;

        private NeigeItemsLoadListener(ManagedItemSourceProvider resolver,
                Consumer<ManagedItemSourceProvider> loadedHandler) {
            this.resolver = resolver;
            this.loadedHandler = loadedHandler;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onItemsLoaded(PluginReloadEvent.Post event) {
            loadedHandler.accept(resolver);
        }
    }
}
