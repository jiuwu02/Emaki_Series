package emaki.jiuwu.craft.corelib.api.placeholder;

import emaki.jiuwu.craft.corelib.api.action.ActionContext;

public interface PlaceholderResolver {

    String resolve(ActionContext context, String text);
}