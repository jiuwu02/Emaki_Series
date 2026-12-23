package emaki.jiuwu.craft.corelib.api.assembly;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationLedger;
import emaki.jiuwu.craft.corelib.api.assembly.ItemPresentationSnapshot;

import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemLayerCodecRegistry;

import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemLayerSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.pdc.PdcPartition;
import emaki.jiuwu.craft.corelib.api.pdc.PdcService;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.assembly.NamespaceRegistry;

public final class AssemblyDataManager {

    private static final String SCHEMA_VERSION = "schema_version";
    private static final String BASE_SOURCE = "base_source";
    private static final String BASE_AMOUNT = "base_amount";
    private static final String BASE_CUSTOM_NAME = "base_custom_name";
    private static final String BASE_LORE = "base_lore";
    private static final String ACTIVE_LAYERS = "active_layers";
    private static final String ASSEMBLY_SIGNATURE = "assembly_signature";
    private static final String OPERATIONS = "operations";
    private static final String PRESENTATION_SNAPSHOT = "presentation_snapshot";

    private static final String ITEM_PREFIX = "item" + PdcPartition.SEPARATOR;

    private static final String SNAPSHOT_SUFFIX = "_snapshot";

    private static final Set<String> ITEM_FIELDS = Set.of(
            SCHEMA_VERSION,
            BASE_SOURCE,
            BASE_AMOUNT,
            BASE_CUSTOM_NAME,
            BASE_LORE,
            ACTIVE_LAYERS,
            ASSEMBLY_SIGNATURE,
            OPERATIONS,
            PRESENTATION_SNAPSHOT,
            ItemOperationLedger.EXTERNAL_CUSTOM_NAME_FIELD
    );

    private final PdcService pdcService;
    private final PdcPartition itemPartition;
    private final PdcPartition rootPartition;
    private final NamespaceRegistry namespaceRegistry;
    private final EmakiItemLayerCodecRegistry codecRegistry;

    AssemblyDataManager(NamespaceRegistry namespaceRegistry,
            EmakiItemLayerCodecRegistry codecRegistry) {
        this(namespaceRegistry, codecRegistry, null);
    }

    AssemblyDataManager(NamespaceRegistry namespaceRegistry,
            EmakiItemLayerCodecRegistry codecRegistry,
            DebugLoggerAccess debugLogger) {
        this.namespaceRegistry = Objects.requireNonNull(namespaceRegistry, "namespaceRegistry");
        this.codecRegistry = Objects.requireNonNull(codecRegistry, "codecRegistry");
        this.pdcService = new PdcService("emaki", "pdc", debugLogger);
        this.itemPartition = pdcService.partition("item");
        this.rootPartition = pdcService.partition("");
    }

    public boolean isEmakiItem(ItemStack itemStack) {
        return pdcService.get(itemStack, itemPartition,
                        SCHEMA_VERSION, PersistentDataType.INTEGER) != null
                && pdcService.get(itemStack, itemPartition,
                        BASE_SOURCE, PersistentDataType.STRING) != null;
    }

    public ItemSourceRef readBaseSource(ItemStack itemStack) {
        String shorthand = pdcService.get(
                itemStack, itemPartition, BASE_SOURCE, PersistentDataType.STRING);
        return Texts.isBlank(shorthand) ? null : ItemSourceUtil.parseShorthand(shorthand);
    }

    public int readBaseAmount(ItemStack itemStack) {
        Integer amount = pdcService.get(
                itemStack, itemPartition, BASE_AMOUNT, PersistentDataType.INTEGER);
        return amount == null || amount <= 0 ? 1 : amount;
    }

    public String readBaseCustomName(ItemStack itemStack) {
        String customName = pdcService.get(
                itemStack, itemPartition, BASE_CUSTOM_NAME, PersistentDataType.STRING);
        return Texts.toStringSafe(customName);
    }

    public List<String> readBaseLore(ItemStack itemStack) {
        String payload = pdcService.get(
                itemStack, itemPartition, BASE_LORE, PersistentDataType.STRING);
        if (Texts.isBlank(payload)) {
            return List.of();
        }
        try {
            return Texts.asStringList(YamlFiles.load(payload).get("lore"));
        } catch (RuntimeException _) {
            return List.of();
        }
    }

    public List<String> readActiveLayers(ItemStack itemStack) {
        String raw = pdcService.get(
                itemStack, itemPartition, ACTIVE_LAYERS, PersistentDataType.STRING);
        if (Texts.isBlank(raw)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String entry : raw.split(",")) {
            String normalized = Texts.normalizeId(entry);
            if (!normalized.isBlank()) {
                result.add(normalized);
            }
        }
        return result.isEmpty() ? List.of() : namespaceRegistry.orderNamespaces(result);
    }

    Map<String, EmakiItemLayerSnapshot> readLayerSnapshots(ItemStack itemStack) {
        if (itemStack == null) {
            return Map.of();
        }
        Map<String, EmakiItemLayerSnapshot> result = new LinkedHashMap<>();
        for (String namespaceId : readActiveLayers(itemStack)) {
            EmakiItemLayerSnapshot snapshot = readLayerSnapshot(itemStack, namespaceId);
            if (snapshot != null) {
                result.put(namespaceId, snapshot);
            }
        }
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    public EmakiItemLayerSnapshot readLayerSnapshot(ItemStack itemStack, String namespaceId) {
        if (itemStack == null || Texts.isBlank(namespaceId)) {
            return null;
        }
        String normalized = Texts.normalizeId(namespaceId);
        return pdcService.readBlob(
                itemStack, rootPartition, normalized + SNAPSHOT_SUFFIX, codecRegistry.codecFor(namespaceId));
    }

    public ItemPresentationSnapshot readPresentationSnapshot(ItemStack itemStack) {
        if (itemStack == null) {
            return null;
        }
        String payload = pdcService.get(
                itemStack, itemPartition, PRESENTATION_SNAPSHOT, PersistentDataType.STRING);
        return ItemPresentationSnapshot.decodeStrict(payload);
    }

    public void copyPersistentDataForCommit(ItemStack existingItem, ItemStack targetItem) {
        if (existingItem == null || targetItem == null) {
            return;
        }
        ItemMeta targetMeta = targetItem.getItemMeta();
        if (targetMeta == null || existingItem.getType().isAir()) {
            return;
        }
        existingItem.getPersistentDataContainer().copyTo(targetMeta.getPersistentDataContainer(), true);
        targetItem.setItemMeta(targetMeta);
    }

    public Set<NamespacedKey> nonOwnedKeys(ItemStack itemStack, Iterable<String> layerNamespaceIds) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return Set.of();
        }
        Set<NamespacedKey> result = new LinkedHashSet<>();
        for (NamespacedKey key : itemStack.getPersistentDataContainer().getKeys()) {
            if (!isOwnedKey(key, layerNamespaceIds)) {
                result.add(key);
            }
        }
        return result.isEmpty() ? Set.of() : Set.copyOf(result);
    }

    public boolean containsKeys(ItemStack itemStack, Set<NamespacedKey> expectedKeys) {
        if (expectedKeys == null || expectedKeys.isEmpty()) {
            return true;
        }
        if (itemStack == null || itemStack.getType().isAir()) {
            return false;
        }
        for (NamespacedKey expectedKey : expectedKeys) {
            if (!itemStack.getPersistentDataContainer().has(expectedKey)) {
                return false;
            }
        }
        return true;
    }

    public void writeAssemblyData(ItemStack itemStack,
            int currentSchemaVersion,
            ItemSourceRef baseSource,
            int amount,
            String baseCustomName,
            List<String> baseLore,
            List<String> activeLayers,
            List<String> previousActiveLayers,
            String assemblySignature,
            Iterable<EmakiItemLayerSnapshot> snapshots) {
        pdcService.set(itemStack, itemPartition, SCHEMA_VERSION, PersistentDataType.INTEGER, currentSchemaVersion);
        pdcService.set(itemStack, itemPartition, BASE_SOURCE, PersistentDataType.STRING, ItemSourceUtil.toShorthand(baseSource));
        pdcService.set(itemStack, itemPartition, BASE_AMOUNT, PersistentDataType.INTEGER, amount);
        if (Texts.isBlank(baseCustomName)) {
            pdcService.remove(itemStack, itemPartition, BASE_CUSTOM_NAME);
        } else {
            pdcService.set(itemStack, itemPartition, BASE_CUSTOM_NAME, PersistentDataType.STRING, baseCustomName);
        }
        writeBaseLore(itemStack, baseLore);
        pdcService.set(itemStack, itemPartition, ACTIVE_LAYERS, PersistentDataType.STRING, String.join(",", activeLayers));
        pdcService.set(itemStack, itemPartition, ASSEMBLY_SIGNATURE, PersistentDataType.STRING, assemblySignature);

        clearInactiveLayerSnapshots(itemStack, previousActiveLayers, activeLayers);
        if (snapshots == null) {
            return;
        }
        for (EmakiItemLayerSnapshot snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            String normalized = Texts.normalizeId(snapshot.namespaceId());
            pdcService.writeBlob(itemStack, rootPartition, normalized + SNAPSHOT_SUFFIX,
                    codecRegistry.codecFor(snapshot.namespaceId()), snapshot);
        }
    }

    public boolean writePresentationSnapshot(ItemStack itemStack, ItemPresentationSnapshot snapshot) {
        if (itemStack == null || snapshot == null) {
            return false;
        }
        String encoded = ItemPresentationSnapshot.CODEC.encode(snapshot);
        if (Texts.isBlank(encoded)) {
            return false;
        }
        pdcService.set(itemStack, itemPartition, PRESENTATION_SNAPSHOT, PersistentDataType.STRING, encoded);
        ItemPresentationSnapshot restored = readPresentationSnapshot(itemStack);
        return snapshot.equals(restored);
    }

    private boolean isOwnedKey(NamespacedKey key, Iterable<String> layerNamespaceIds) {
        if (key == null || !"emaki".equals(key.getNamespace())) {
            return false;
        }
        String path = key.getKey();

        if (path.startsWith(ITEM_PREFIX)) {
            return ITEM_FIELDS.contains(path.substring(ITEM_PREFIX.length()));
        }
        if (layerNamespaceIds == null) {
            return false;
        }
        for (String namespaceId : layerNamespaceIds) {
            String normalized = Texts.normalizeId(namespaceId);
            if (normalized.isBlank()) {
                continue;
            }
            if (path.equals(normalized + SNAPSHOT_SUFFIX)) {
                return true;
            }
        }
        return false;
    }

    private void writeBaseLore(ItemStack itemStack, List<String> baseLore) {
        if (baseLore == null || baseLore.isEmpty()) {
            pdcService.remove(itemStack, itemPartition, BASE_LORE);
            return;
        }
        List<String> lines = baseLore.stream().map(Texts::toStringSafe).toList();
        pdcService.set(itemStack, itemPartition, BASE_LORE, PersistentDataType.STRING, YamlFiles.dump(Map.of("lore", lines)));
    }

    private void clearInactiveLayerSnapshots(ItemStack itemStack,
            List<String> previousActiveLayers,
            List<String> activeLayers) {
        if (itemStack == null || previousActiveLayers == null || previousActiveLayers.isEmpty()) {
            return;
        }
        List<String> currentActiveLayers = activeLayers == null ? List.of() : activeLayers;
        for (String namespaceId : previousActiveLayers) {
            String normalized = Texts.normalizeId(namespaceId);
            if (normalized.isBlank() || currentActiveLayers.contains(normalized)) {
                continue;
            }
            pdcService.remove(itemStack, rootPartition, normalized + SNAPSHOT_SUFFIX);
        }
    }
}
