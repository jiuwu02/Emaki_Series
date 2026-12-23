package emaki.jiuwu.craft.corelib.api.editor;

public record EditorMenuMeta(String id,
        String titleKey,
        String parent,
        String[] structuralRoot,
        boolean paginated) {
}