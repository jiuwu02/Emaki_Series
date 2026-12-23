package emaki.jiuwu.craft.corelib.placeholder;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;

/** Bridges an API placeholder expansion onto PlaceholderAPI. */
public final class ApiPlaceholderExpansion extends PlaceholderExpansion {

    private final AbstractEmakiPlaceholderExpansion delegate;

    public ApiPlaceholderExpansion(AbstractEmakiPlaceholderExpansion delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getIdentifier() {
        return delegate.getIdentifier();
    }

    @Override
    public String getAuthor() {
        return delegate.getAuthor();
    }

    @Override
    public String getVersion() {
        return delegate.getVersion();
    }

    @Override
    public boolean persist() {
        return delegate.persist();
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        return delegate.onRequest(player, params);
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        return delegate.onPlaceholderRequest(player, params);
    }
}
