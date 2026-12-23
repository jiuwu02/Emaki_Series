package emaki.jiuwu.craft.corelib.api.assembly;
import emaki.jiuwu.craft.corelib.api.assembly.LedgerNameComposer;
import emaki.jiuwu.craft.corelib.api.assembly.OperationTemplateRenderer;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationBaseView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import emaki.jiuwu.craft.corelib.api.item.ItemTextBridge;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import net.kyori.adventure.text.Component;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationEntry;

public final class ItemOperationReplayer {

    public List<ItemOperationEntry> replay(ItemStack itemStack, List<ItemOperationEntry> entries) {
        if (itemStack == null || itemStack.getType().isAir() || entries == null || entries.isEmpty()) {
            return entries == null ? List.of() : List.copyOf(entries);
        }
        List<ItemOperationEntry> refreshedEntries = replayLore(itemStack, entries);
        replayNameOperations(itemStack, refreshedEntries);
        return refreshedEntries;
    }

    public List<ItemOperationEntry> replayFromBase(ItemStack itemStack,
            ItemOperationBaseView baseView,
            List<ItemOperationEntry> entries) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return entries == null ? List.of() : List.copyOf(entries);
        }
        applyBaseView(itemStack, baseView);
        return replay(itemStack, entries);
    }

    public ReplayResult renderFromBase(ItemStack template,
            ItemOperationBaseView baseView,
            List<ItemOperationEntry> entries) {
        if (template == null || template.getType().isAir()) {
            return new ReplayResult(null, entries == null ? List.of() : List.copyOf(entries));
        }
        ItemStack rendered = template.clone();
        List<ItemOperationEntry> refreshedEntries = replayFromBase(rendered, baseView, entries);
        return new ReplayResult(rendered, refreshedEntries);
    }

    public ItemOperationBaseView resolveBaseView(ItemStack itemStack, List<ItemOperationEntry> entries) {
        List<ItemOperationEntry> safeEntries = entries == null ? List.of() : entries;
        List<String> baseLore = firstRecordedLoreBaseline(safeEntries);
        if (baseLore == null) {
            baseLore = currentLore(itemStack);
        }
        String baseCustomName = firstRecordedNameBaseline(safeEntries);
        if (baseCustomName == null) {
            baseCustomName = currentCustomName(itemStack);
        }
        return new ItemOperationBaseView(baseCustomName, baseLore);
    }

    List<ItemOperationEntry> replayLore(ItemStack itemStack, List<ItemOperationEntry> entries) {
        if (itemStack == null || itemStack.getType().isAir() || entries == null || entries.isEmpty()) {
            return entries == null ? List.of() : List.copyOf(entries);
        }
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta == null || !hasLoreRecords(entries)) {
            return List.copyOf(entries);
        }
        List<ItemOperationEntry> refreshedEntries = replayLoreOperations(itemMeta, entries);
        itemStack.setItemMeta(itemMeta);
        return refreshedEntries;
    }

    private void applyBaseView(ItemStack itemStack, ItemOperationBaseView baseView) {
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta == null) {
            return;
        }
        ItemOperationBaseView safeBase = baseView == null
                ? new ItemOperationBaseView("", List.of())
                : baseView;
        ItemTextBridge.customName(itemMeta, Texts.isBlank(safeBase.customName())
                ? null
                : MiniMessages.parse(safeBase.customName()));
        ItemTextBridge.setLoreLines(itemMeta, safeBase.lore());
        itemStack.setItemMeta(itemMeta);
    }

    private void replayNameOperations(ItemStack itemStack, List<ItemOperationEntry> entries) {
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (itemMeta == null) {
            return;
        }
        Component current = null;
        for (ItemOperationEntry entry : entries) {
            if (entry == null || entry.nameRecords() == null || entry.nameRecords().isEmpty()) {
                continue;
            }
            if (current == null) {
                current = LedgerNameComposer.resolveBaseName(itemStack, itemMeta);
            }
            current = LedgerNameComposer.composeFromRecords(current, entry.nameRecords());
        }
        if (current != null) {
            LedgerNameComposer.writeName(itemStack, itemMeta, current);
        }
    }

    private boolean hasLoreRecords(List<ItemOperationEntry> entries) {
        for (ItemOperationEntry entry : entries) {
            if (entry != null && entry.loreRecords() != null && !entry.loreRecords().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private List<ItemOperationEntry> replayLoreOperations(ItemMeta itemMeta, List<ItemOperationEntry> entries) {
        List<String> currentLore = new ArrayList<>();
        List<String> existingLore = ItemTextBridge.loreLines(itemMeta);
        if (existingLore != null) {
            currentLore.addAll(existingLore);
        }
        List<ItemOperationEntry> refreshedEntries = new ArrayList<>(entries.size());
        for (ItemOperationEntry entry : entries) {
            if (entry == null || entry.loreRecords() == null || entry.loreRecords().isEmpty()) {
                if (entry != null) {
                    refreshedEntries.add(entry);
                }
                continue;
            }
            List<ItemOperationEntry.LoreOperationRecord> refreshedRecords = new ArrayList<>();
            for (ItemOperationEntry.LoreOperationRecord record : entry.loreRecords()) {
                if (record == null) {
                    continue;
                }
                refreshedRecords.add(refreshedRecords.isEmpty()
                        ? new ItemOperationEntry.LoreOperationRecord(
                                record.action(),
                                record.renderedLines(),
                                record.anchor(),
                                record.originalLines(),
                                new ArrayList<>(currentLore),
                                record.requestedIndex(),
                                record.regexPattern(),
                                record.regexReplacement()
                        )
                        : new ItemOperationEntry.LoreOperationRecord(
                                record.action(),
                                record.renderedLines(),
                                record.anchor(),
                                record.originalLines(),
                                record.requestedIndex(),
                                record.regexPattern(),
                                record.regexReplacement()
                        ));
                replayLoreOperation(currentLore, record);
            }
            refreshedEntries.add(new ItemOperationEntry(
                    entry.operationId(),
                    entry.sourceNamespace(),
                    entry.timestamp(),
                    entry.nameRecords(),
                    refreshedRecords
            ));
        }
        ItemTextBridge.setLoreLines(itemMeta, currentLore);
        return List.copyOf(refreshedEntries);
    }

    private List<String> firstRecordedLoreBaseline(List<ItemOperationEntry> entries) {
        for (ItemOperationEntry entry : entries) {
            if (entry == null || entry.loreRecords() == null) {
                continue;
            }
            for (ItemOperationEntry.LoreOperationRecord record : entry.loreRecords()) {
                if (record != null && record.beforeRecorded()) {
                    return List.copyOf(record.beforeLines());
                }
            }
        }
        return null;
    }

    private String firstRecordedNameBaseline(List<ItemOperationEntry> entries) {
        for (ItemOperationEntry entry : entries) {
            if (entry == null || entry.nameRecords() == null) {
                continue;
            }
            for (ItemOperationEntry.NameOperationRecord record : entry.nameRecords()) {
                if (record != null) {
                    return record.originalValue();
                }
            }
        }
        return null;
    }

    private void replayLoreOperation(List<String> lore, ItemOperationEntry.LoreOperationRecord record) {
        String action = record.action();
        List<String> renderedLines = record.renderedLines();
        String anchor = record.anchor();
        switch (action) {
            case "append" -> lore.addAll(renderedLines);
            case "prepend" -> prepend(lore, renderedLines);
            case "insert_below" -> insert(lore, renderedLines, anchor, true);
            case "insert_above" -> insert(lore, renderedLines, anchor, false);
            case "replace_line" -> replaceLine(lore, renderedLines, anchor);
            case "replace_text" -> replaceText(lore, renderedLines, anchor, false, record.requestedIndex());
            case "replace_text_all" -> replaceText(lore, renderedLines, anchor, true, 0);
            case "delete_line" -> deleteLines(lore, anchor);
            case "regex_replace" -> regexReplace(lore, record.regexPattern(), record.regexReplacement());
            default -> {
            }
        }
    }

    private void prepend(List<String> lore, List<String> renderedLines) {
        if (renderedLines == null || renderedLines.isEmpty()) {
            return;
        }
        lore.addAll(0, renderedLines);
    }

    private void insert(List<String> lore, List<String> renderedLines, String anchor, boolean below) {
        if (renderedLines == null || renderedLines.isEmpty()) {
            return;
        }
        lore.addAll(findInsertIndex(lore, anchor, below), renderedLines);
    }

    private int findInsertIndex(List<String> lore, String anchor, boolean below) {
        if (Texts.isBlank(anchor)) {
            return below ? lore.size() : 0;
        }
        for (int index = 0; index < lore.size(); index++) {
            if (Texts.toStringSafe(lore.get(index)).contains(anchor)) {
                return below ? index + 1 : index;
            }
        }
        return lore.size();
    }

    private void replaceLine(List<String> lore, List<String> renderedLines, String anchor) {
        if (Texts.isBlank(anchor)) {
            return;
        }
        String replacement = renderedLines == null || renderedLines.isEmpty() ? "" : renderedLines.get(0);
        for (int index = 0; index < lore.size(); index++) {
            if (Texts.toStringSafe(lore.get(index)).contains(anchor)) {
                lore.set(index, Texts.toStringSafe(replacement));
                return;
            }
        }
    }

    private void replaceText(List<String> lore,
            List<String> renderedLines,
            String anchor,
            boolean replaceAll,
            int requestedIndex) {
        if (Texts.isBlank(anchor)) {
            return;
        }
        String replacement = renderedLines == null || renderedLines.isEmpty() ? "" : renderedLines.get(0);
        List<Integer> matches = new ArrayList<>();
        for (int index = 0; index < lore.size(); index++) {
            String current = Texts.toStringSafe(lore.get(index));
            if (!current.contains(anchor)) {
                continue;
            }
            if (replaceAll) {
                lore.set(index, current.replace(anchor, replacement));
            } else {
                matches.add(index);
            }
        }
        if (replaceAll || matches.isEmpty()) {
            return;
        }
        int targetIndex;
        if (requestedIndex <= 0) {
            targetIndex = matches.get(0);
        } else if (requestedIndex <= matches.size()) {
            targetIndex = matches.get(requestedIndex - 1);
        } else {
            targetIndex = matches.get(matches.size() - 1);
        }
        String current = Texts.toStringSafe(lore.get(targetIndex));
        lore.set(targetIndex, current.replace(anchor, replacement));
    }

    private void regexReplace(List<String> lore, String regexPattern, String replacement) {
        if (lore == null || Texts.isBlank(regexPattern)) {
            return;
        }
        for (int index = 0; index < lore.size(); index++) {
            lore.set(index, OperationTemplateRenderer.replaceRegex(
                    lore.get(index),
                    regexPattern,
                    replacement,
                    Map.of()
            ));
        }
    }

    private void deleteLines(List<String> lore, String anchor) {
        if (Texts.isBlank(anchor)) {
            return;
        }
        for (int index = lore.size() - 1; index >= 0; index--) {
            if (Texts.toStringSafe(lore.get(index)).contains(anchor)) {
                lore.remove(index);
            }
        }
    }

    private List<String> currentLore(ItemStack itemStack) {
        if (itemStack == null) {
            return List.of();
        }
        ItemMeta itemMeta = itemStack.getItemMeta();
        List<String> lore = ItemTextBridge.loreLines(itemMeta);
        return lore == null || lore.isEmpty() ? List.of() : List.copyOf(lore);
    }

    private String currentCustomName(ItemStack itemStack) {
        if (itemStack == null) {
            return "";
        }
        ItemMeta itemMeta = itemStack.getItemMeta();
        if (!ItemTextBridge.hasCustomName(itemMeta)) {
            return "";
        }
        return MiniMessages.serialize(ItemTextBridge.customName(itemMeta));
    }

    public static record ReplayResult(ItemStack itemStack, List<ItemOperationEntry> entries) {

        public ReplayResult {
            entries = entries == null || entries.isEmpty() ? List.of() : List.copyOf(entries);
        }
    }
}
