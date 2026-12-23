package emaki.jiuwu.craft.corelib.api.item;

import emaki.jiuwu.craft.corelib.api.item.MinecraftItemComponentCatalog;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.item.ItemBuildIssue;
import emaki.jiuwu.craft.corelib.api.item.ItemComponentCapability;
import emaki.jiuwu.craft.corelib.api.item.ItemComponentPatch;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

public final class PaperItemComponentBridge {

    private static final Logger LOGGER = EmakiLog.of("EmakiCoreLib");

    private final Map<String, DataComponentType> runtimeTypes = discoverRuntimeTypes();

    public DataComponentType componentType(String componentId) {
        return runtimeTypes.get(componentId);
    }

    public boolean supports(String componentId) {
        return runtimeTypes.containsKey(componentId);
    }

    public boolean isNonValued(String componentId) {
        return componentType(componentId) instanceof DataComponentType.NonValued;
    }

    public ItemStack parseItemStack(String itemSyntax) {
        return Bukkit.getItemFactory().createItemStack(itemSyntax);
    }

    public boolean apply(ItemStack target,
            String componentId,
            ItemComponentPatch patch,
            MinecraftComponentValueCodec codec,
            List<ItemBuildIssue> issues) {
        DataComponentType type = componentType(componentId);
        if (target == null || type == null || patch == null) {
            return false;
        }
        try {
            switch (patch.operation()) {
                case UNSET -> target.unsetData(type);
                case RESET -> target.resetData(type);
                case SET -> applySet(target, componentId, type, patch.value(), codec);
            }
            return true;
        } catch (IllegalArgumentException exception) {
            issues.add(ItemBuildIssue.error(componentId, "组件值无效: " + message(exception)));
        } catch (RuntimeException | LinkageError exception) {
            issues.add(ItemBuildIssue.error(componentId, "Paper 组件桥接失败: " + message(exception)));
        }
        return false;
    }

    public List<ItemComponentCapability> capabilities(MinecraftItemComponentCatalog catalog) {
        Set<String> ids = new LinkedHashSet<>(catalog.entries().keySet());
        ids.addAll(runtimeTypes.keySet());
        List<ItemComponentCapability> result = new ArrayList<>(ids.size());
        for (String id : ids) {
            MinecraftItemComponentCatalog.Entry entry = catalog.entry(id);
            boolean runtimeSupported = supports(id);
            result.add(new ItemComponentCapability(
                    id,
                    runtimeSupported,
                    runtimeSupported,
                    entry == null ? "原版组件语法" : entry.valueFormat()
            ));
        }
        result.sort(Comparator.comparing(ItemComponentCapability::componentId));
        return List.copyOf(result);
    }

    private void applySet(ItemStack target,
            String componentId,
            DataComponentType type,
            Object value,
            MinecraftComponentValueCodec codec) {
        String materialId = target.getType().getKey().toString();
        String encoded = codec.encode(componentId, value, type instanceof DataComponentType.NonValued);
        ItemStack decoded = parseItemStack(materialId + "[" + componentId + "=" + encoded + "]");
        if (decoded == null || !decoded.isDataOverridden(type)) {
            throw new IllegalArgumentException("原版解析器未产生被覆盖的值.");
        }
        target.copyDataFrom(decoded, candidate -> candidate.equals(type));
    }

    private Map<String, DataComponentType> discoverRuntimeTypes() {
        Map<String, DataComponentType> result = new LinkedHashMap<>();
        discoverStaticTypes(result);
        discoverRegistryTypes(result);
        return Collections.unmodifiableMap(result);
    }

    private void discoverStaticTypes(Map<String, DataComponentType> destination) {
        try {
            for (Field field : DataComponentTypes.class.getFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Object value = field.get(null);
                addType(destination, value);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            LogTags.send(LOGGER, LogTag.COMPONENT, Level.WARNING, "component.static_discovery_failed", Map.of("error", message(exception)));
        }
    }

    private void discoverRegistryTypes(Map<String, DataComponentType> destination) {
        try {
            for (DataComponentType value : Registry.DATA_COMPONENT_TYPE) {
                addType(destination, value);
            }
        } catch (RuntimeException | LinkageError exception) {
            LogTags.send(LOGGER, LogTag.COMPONENT, Level.WARNING, "component.registry_discovery_failed", Map.of("error", message(exception)));
        }
    }

    private void addType(Map<String, DataComponentType> destination, Object value) {
        if (!(value instanceof DataComponentType type) || type.getKey() == null) {
            return;
        }
        destination.put(type.getKey().toString(), type);
    }

    private String message(Throwable throwable) {
        String message = throwable == null ? null : throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }
}