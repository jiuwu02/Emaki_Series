package emaki.jiuwu.craft.corelib.api.editor;

import java.nio.file.Path;
import java.util.function.Consumer;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

/** API-facing facade of the editor service. */
public interface EditorHost {

    String TEMPLATE_PAGE = "editor_page_gui";
    String TEMPLATE_BROWSER = "editor_browser_gui";
    String MENU_LIST_ENTRIES = "list_entries";
    String KEY_CURRENT_PAGE = "current_page";
    String KEY_TOTAL_PAGES = "total_pages";
    String KEY_MENU_TITLE = "menu_title";
    String KEY_ENTRY_COUNT = "entry_count";
    String TYPE_FIELD_ENTRY = "field_entry";
    String TYPE_BACK_PARENT = "back_parent";
    String TYPE_BACK_HOME = "back_home";
    String TYPE_CONFIRM = "confirm";
    String TYPE_PAGE_PREV = "page_prev";
    String TYPE_PAGE_NEXT = "page_next";
    String TYPE_PAGE_INFO = "page_info";
    String TYPE_CLOSE = "close";
    String TYPE_BACK = "back";
    String TYPE_FILLER = "filler";
    String CONTEXT_LIST_PATH = "list_path";

    JavaPlugin plugin();

    GuiService gui();

    GuiTemplateLoader templates();

    MessageAccess messages();

    EditorModule module();

    EditorEditService editService();

    EditorRenderer renderer();

    EditorInput input();

    EditorSession session(Player player);

    EditorSession open(Player player, Path file, String label, EditorValidator validator, @Nullable Object returnTarget);

    void openMenu(EditorSession session, String menuId);

    void push(EditorSession session, EditorSession.MenuRef ref);

    void goHome(EditorSession session);

    void goBack(EditorSession session);

    void refresh(EditorSession session);

    void close(Player player);

    void closeAll();

    void flushAll();

    void openBrowser(Player player);

    EditorDocument.SaveResult mutate(EditorSession session, EditorField field, String label, boolean reset, Consumer<YamlTextDocument> mutation);

    void resetValue(EditorSession session, EditorField field, String label, String... path);

    void appendListLine(EditorSession session, EditorField field, String label, String listPath);

    void removeLastListLine(EditorSession session, EditorField field, String label, String listPath);
}
