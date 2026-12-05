package emaki.jiuwu.craft.chat.routing;

import java.util.Set;
import java.util.UUID;

public interface TeamLookup {

    TeamLookup NOOP = new TeamLookup() {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public Set<UUID> teammates(UUID player) {
            return Set.of();
        }
    };

    boolean available();

    Set<UUID> teammates(UUID player);
}
