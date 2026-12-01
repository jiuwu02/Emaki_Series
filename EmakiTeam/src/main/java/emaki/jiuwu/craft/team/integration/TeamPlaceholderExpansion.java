package emaki.jiuwu.craft.team.integration;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.OfflinePlayer;

import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.service.TeamService;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;

public final class TeamPlaceholderExpansion extends PlaceholderExpansion {

    private final String version;
    private final TeamService teams;
    private final BonusService bonuses;

    public TeamPlaceholderExpansion(String version, TeamService teams, BonusService bonuses) {
        this.version = version;
        this.teams = teams;
        this.bonuses = bonuses;
    }

    @Override
    public String getIdentifier() {
        return "emakiteam";
    }

    @Override
    public String getAuthor() {
        return "JiuWu";
    }

    @Override
    public String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String key = params == null ? "" : params.toLowerCase(Locale.ROOT);
        if ("team_count".equals(key)) {
            return String.valueOf(teams.registry().teams().size());
        }
        if (player == null) {
            return "";
        }
        UUID playerId = player.getUniqueId();
        switch (key) {
            case "team_name" -> {
                TeamSnapshot snapshot = teams.snapshotOf(playerId);
                return snapshot.isEmpty() ? "" : snapshot.name();
            }
            case "member_count" -> {
                TeamSnapshot snapshot = teams.snapshotOf(playerId);
                return snapshot.isEmpty() ? "" : String.valueOf(snapshot.members().size());
            }
            case "member_max" -> {
                TeamSnapshot snapshot = teams.snapshotOf(playerId);
                return snapshot.isEmpty() ? "" : String.valueOf(snapshot.maxMembers());
            }
            case "role" -> {
                return teams.roleOf(playerId);
            }
            case "contribution" -> {
                return String.valueOf(contributionOf(playerId));
            }
            case "bonus_exp" -> {
                return String.valueOf(bonuses.bonusFor(playerId).expMultiplier());
            }
            case "bonus_drop" -> {
                return String.valueOf(bonuses.bonusFor(playerId).dropQuantityMultiplier());
            }
            default -> {
                return "";
            }
        }
    }

    private long contributionOf(UUID playerId) {
        TeamSnapshot snapshot = teams.snapshotOf(playerId);
        for (TeamMemberView member : snapshot.members()) {
            if (member.playerId().equals(playerId)) {
                return member.contribution();
            }
        }
        return 0L;
    }
}
