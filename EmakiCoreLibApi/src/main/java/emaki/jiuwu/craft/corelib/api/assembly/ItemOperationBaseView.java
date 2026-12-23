package emaki.jiuwu.craft.corelib.api.assembly;

import java.util.List;

import emaki.jiuwu.craft.corelib.api.text.Texts;

public record ItemOperationBaseView(String customName, List<String> lore) {

    public ItemOperationBaseView {
        customName = Texts.toStringSafe(customName);
        lore = lore == null || lore.isEmpty() ? List.of() : List.copyOf(lore);
    }
}