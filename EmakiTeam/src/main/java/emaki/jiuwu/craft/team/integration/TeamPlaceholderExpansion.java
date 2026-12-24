package emaki.jiuwu.craft.team.integration;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSettingsView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.RoleDef;
import emaki.jiuwu.craft.team.service.TeamService;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;

public final class TeamPlaceholderExpansion extends PlaceholderExpansion {

    private static final String MEMBER_PREFIX = "member_";
    private static final String LEADER_PREFIX = "leader_";

    private final String version;
    private final TeamService teams;
    private final BonusService bonuses;
    private final java.util.function.Supplier<AppConfig> config;

    public TeamPlaceholderExpansion(String version, TeamService teams, BonusService bonuses,
            java.util.function.Supplier<AppConfig> config) {
        this.version = version;
        this.teams = teams;
        this.bonuses = bonuses;
        this.config = config;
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
        String raw = params == null ? "" : params.trim();
        String key = raw.toLowerCase(Locale.ROOT);
        if ("team_count".equals(key)) {
            return String.valueOf(teams.registry().teams().size());
        }
        if (player == null) {
            return "in_team".equals(key) || "is_leader".equals(key) ? "false" : "";
        }
        UUID playerId = player.getUniqueId();
        TeamSnapshot snapshot = teams.snapshotOf(playerId);
        if (key.startsWith(MEMBER_PREFIX)) {
            return resolveMember(snapshot, raw.substring(MEMBER_PREFIX.length()));
        }
        if (key.startsWith(LEADER_PREFIX)) {
            return resolveLeader(snapshot, key.substring(LEADER_PREFIX.length()));
        }
        return resolveTeam(playerId, snapshot, key);
    }

    private String resolveTeam(UUID playerId, TeamSnapshot snapshot, String key) {
        switch (key) {
            case "in_team" -> {
                return Boolean.toString(!snapshot.isEmpty());
            }
            case "is_leader" -> {
                return Boolean.toString(!snapshot.isEmpty() && playerId.equals(snapshot.leaderId()));
            }
            case "team_name" -> {
                return snapshot.isEmpty() ? "" : snapshot.name();
            }
            case "member_count" -> {
                return snapshot.isEmpty() ? "" : String.valueOf(snapshot.members().size());
            }
            case "member_max" -> {
                return snapshot.isEmpty() ? "" : String.valueOf(snapshot.maxMembers());
            }
            case "role" -> {
                return teams.roleOf(playerId);
            }
            case "role_display" -> {
                return roleDisplay(teams.roleOf(playerId));
            }
            case "contribution" -> {
                return String.valueOf(contributionOf(snapshot, playerId));
            }
            case "bonus_exp" -> {
                return String.valueOf(bonuses.bonusFor(playerId).expMultiplier());
            }
            case "bonus_drop" -> {
                return String.valueOf(bonuses.bonusFor(playerId).dropQuantityMultiplier());
            }
            case "member_index" -> {
                return indexOf(snapshot, playerId);
            }
            case "team_bonus_exp" -> {
                return snapshot.isEmpty() ? "" : String.valueOf(bonuses.bonusFor(playerId).expMultiplier());
            }
            case "team_bonus_drop" -> {
                return snapshot.isEmpty() ? "" : String.valueOf(bonuses.bonusFor(playerId).dropQuantityMultiplier());
            }
            default -> {
                return resolveTeamInfo(snapshot, key);
            }
        }
    }

    private String resolveTeamInfo(TeamSnapshot snapshot, String key) {
        if (snapshot.isEmpty()) {
            return "";
        }
        TeamSettingsView settings = teams.settingsOf(snapshot.teamId());
        return switch (key) {
            case "team_id" -> String.valueOf(snapshot.teamId());
            case "team_display_name" -> settings == null ? "" : settings.displayName();
            case "team_created_at" -> String.valueOf(createdAtOf(snapshot));
            case "team_join_mode" -> snapshot.joinMode().id();
            case "team_chat_enabled" -> settings == null ? "" : Boolean.toString(settings.chatEnabled());
            case "team_bonus_enabled" -> settings == null ? "" : Boolean.toString(settings.bonusEnabled());
            case "team_invite_all" -> settings == null ? "" : Boolean.toString(settings.inviteAll());
            case "team_teleport_all" -> settings == null ? "" : Boolean.toString(settings.teleportAll());
            case "member_online_count" -> {
                int online = 0;
                for (TeamMemberView member : snapshot.members()) {
                    if (member.online()) {
                        online++;
                    }
                }
                yield String.valueOf(online);
            }
            case "member_names" -> {
                StringBuilder names = new StringBuilder();
                for (TeamMemberView member : snapshot.members()) {
                    if (names.length() > 0) {
                        names.append(", ");
                    }
                    names.append(member.name());
                }
                yield names.toString();
            }
            default -> "";
        };
    }

    private String resolveLeader(TeamSnapshot snapshot, String key) {
        if (snapshot.isEmpty()) {
            return "";
        }
        UUID leaderId = snapshot.leaderId();
        if ("index".equals(key)) {
            return indexOf(snapshot, leaderId);
        }
        TeamMemberView leader = memberOf(snapshot, leaderId);
        if (leader == null) {
            return "";
        }
        return switch (key) {
            case "name" -> leader.name();
            case "uuid" -> String.valueOf(leader.playerId());
            case "online" -> Boolean.toString(leader.online());
            default -> "";
        };
    }

    private String resolveMember(TeamSnapshot snapshot, String rest) {
        if (snapshot.isEmpty()) {
            return "";
        }
        int bar = rest.indexOf('_');
        if (bar <= 0 || bar >= rest.length() - 1) {
            return "";
        }
        int index;
        try {
            index = Integer.parseInt(rest.substring(0, bar));
        } catch (NumberFormatException exception) {
            return "";
        }
        List<TeamMemberView> members = snapshot.members();
        if (index < 1 || index > members.size()) {
            return "";
        }
        TeamMemberView member = members.get(index - 1);
        String field = rest.substring(bar + 1);
        int open = field.indexOf('{');
        if (open >= 0) {
            return resolveBrace(member, field, open);
        }
        return switch (field.toLowerCase(Locale.ROOT)) {
            case "name" -> member.name();
            case "uuid" -> String.valueOf(member.playerId());
            case "online" -> Boolean.toString(member.online());
            case "role" -> member.roleId();
            case "role_display" -> roleDisplay(member.roleId());
            case "contribution" -> String.valueOf(member.contribution());
            case "joined_at" -> String.valueOf(member.joinedAt());
            case "bonus_exp" -> String.valueOf(bonuses.bonusFor(member.playerId()).expMultiplier());
            case "bonus_drop" -> String.valueOf(bonuses.bonusFor(member.playerId()).dropQuantityMultiplier());
            default -> "";
        };
    }

    private String resolveBrace(TeamMemberView member, String field, int open) {
        int close = field.lastIndexOf('}');
        if (close <= open) {
            return "";
        }
        String inner = field.substring(open + 1, close);
        if (inner.isEmpty()) {
            return "";
        }
        if (open != 0 || !field.endsWith("}")) {
            return "";
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(member.playerId());
        return PlaceholderAPI.setBracketPlaceholders(target, "{" + inner + "}");
    }

    private String indexOf(TeamSnapshot snapshot, UUID playerId) {
        if (snapshot.isEmpty()) {
            return "";
        }
        List<TeamMemberView> members = snapshot.members();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).playerId().equals(playerId)) {
                return String.valueOf(i + 1);
            }
        }
        return "";
    }

    private TeamMemberView memberOf(TeamSnapshot snapshot, UUID playerId) {
        if (playerId == null) {
            return null;
        }
        for (TeamMemberView member : snapshot.members()) {
            if (member.playerId().equals(playerId)) {
                return member;
            }
        }
        return null;
    }

    private long contributionOf(TeamSnapshot snapshot, UUID playerId) {
        TeamMemberView member = memberOf(snapshot, playerId);
        return member == null ? 0L : member.contribution();
    }

    private long createdAtOf(TeamSnapshot snapshot) {
        var team = teams.registry().team(snapshot.teamId());
        return team == null ? 0L : team.createdAt();
    }

    private String roleDisplay(String roleId) {
        if (roleId == null || roleId.isEmpty()) {
            return "";
        }
        RoleDef role = config.get().team().roles().byId(roleId);
        return role == null ? roleId : role.display();
    }
}
