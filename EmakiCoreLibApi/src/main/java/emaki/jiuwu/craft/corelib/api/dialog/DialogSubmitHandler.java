package emaki.jiuwu.craft.corelib.api.dialog;
import emaki.jiuwu.craft.corelib.api.dialog.DialogSubmission;

import org.bukkit.entity.Player;

@Deprecated(forRemoval = false)
public interface DialogSubmitHandler {

    void onSubmit(Player player, DialogSubmission submission);
}
