package emaki.jiuwu.craft.team.storage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;

public final class TeamCodec {

    public static final String DATA_VERSION = "1.0.0";

    private TeamCodec() {
    }

    public static Map<String, Object> teamToMap(TeamRecord team) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("data_version", DATA_VERSION);
        fields.put("name", team.name());
        fields.put("created_at", String.valueOf(team.createdAt()));
        fields.put("leader", String.valueOf(team.leaderId()));
        fields.put("max_members", String.valueOf(team.maxMembers()));
        fields.put("join_mode", team.joinMode().id());
        fields.put("invite_all", String.valueOf(team.inviteAll()));
        fields.put("teleport_all", String.valueOf(team.teleportAll()));
        fields.put("team_version", String.valueOf(team.version()));
        fields.put("display_name", team.displayName());
        fields.put("chat_enabled", String.valueOf(team.chatEnabled()));
        fields.put("bonus_enabled", String.valueOf(team.bonusEnabled()));
        fields.put("source_ref", team.sourceRef());
        List<String> members = new ArrayList<>(team.size());
        for (TeamMember member : team.members()) {
            members.add(member.playerId() + "|" + member.name() + "|" + member.roleId() + "|" + member.joinedAt());
        }
        fields.put("members", members);
        List<String> contributions = new ArrayList<>(team.size());
        for (TeamMember member : team.members()) {
            if (member.contribution() != 0L) {
                contributions.add(member.playerId() + "|" + member.contribution());
            }
        }
        fields.put("contributions", contributions);
        return fields;
    }

    public static TeamRecord teamFromMap(String key, YamlSection entry) {
        try {
            UUID teamId = UUID.fromString(key);
            String version = entry.getString("data_version", "");
            if (!DATA_VERSION.equals(version)) {
                return null;
            }
            UUID leaderId = UUID.fromString(entry.getString("leader", ""));
            String name = entry.getString("name", "");
            if (name.isEmpty()) {
                return null;
            }
            TeamJoinMode joinMode = TeamJoinMode.fromId(entry.getString("join_mode", ""));
            if (joinMode == null) {
                joinMode = TeamJoinMode.APPLY;
            }
            TeamRecord team = new TeamRecord(teamId, name,
                    emaki.jiuwu.craft.team.domain.NameRules.normalize(name),
                    parseLong(entry.getString("created_at", "0"), 0L),
                    leaderId,
                    parseInt(entry.getString("max_members", "4"), 4),
                    joinMode);
            team.setInviteAll(Boolean.parseBoolean(entry.getString("invite_all", "false")));
            team.setTeleportAll(Boolean.parseBoolean(entry.getString("teleport_all", "false")));
            team.setVersion(parseLong(entry.getString("team_version", "0"), 0L));
            team.setDisplayName(entry.getString("display_name", ""));
            team.setChatEnabled(Boolean.parseBoolean(entry.getString("chat_enabled", "true")));
            team.setBonusEnabled(Boolean.parseBoolean(entry.getString("bonus_enabled", "true")));
            team.setSourceRef(entry.getString("source_ref", ""));
            List<String> rows = entry.getStringList("members");
            boolean leaderSeen = false;
            for (String row : rows) {
                String[] parts = row.split("\\|", -1);
                if (parts.length != 4) {
                    continue;
                }
                UUID playerId = UUID.fromString(parts[0]);
                if (playerId.equals(leaderId)) {
                    leaderSeen = true;
                }
                team.addMember(new TeamMember(playerId, parts[1], parts[2], parseLong(parts[3], 0L)));
            }
            for (String row : entry.getStringList("contributions")) {
                String[] parts = row.split("\\|", -1);
                if (parts.length != 2) {
                    continue;
                }
                try {
                    TeamMember member = team.member(UUID.fromString(parts[0]));
                    if (member != null) {
                        team.addMember(member.withContribution(parseLong(parts[1], 0L)));
                    }
                } catch (RuntimeException ignored) {
                }
            }
            if (team.size() == 0 || !leaderSeen) {
                return null;
            }
            return team;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static Map<String, Object> inviteToMap(TeamInvite invite) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("data_version", DATA_VERSION);
        fields.put("team", String.valueOf(invite.teamId()));
        fields.put("from", String.valueOf(invite.from()));
        fields.put("to", String.valueOf(invite.to()));
        fields.put("type", invite.type() == TeamInvite.Type.APPLY ? "apply" : "invite");
        fields.put("created_at", String.valueOf(invite.createdAt()));
        fields.put("expires_at", String.valueOf(invite.expiresAt()));
        return fields;
    }

    public static TeamInvite inviteFromMap(String key, YamlSection entry) {
        try {
            String version = entry.getString("data_version", "");
            if (!DATA_VERSION.equals(version)) {
                return null;
            }
            TeamInvite.Type type = "apply".equals(entry.getString("type", ""))
                    ? TeamInvite.Type.APPLY : TeamInvite.Type.INVITE;
            return new TeamInvite(
                    UUID.fromString(key),
                    UUID.fromString(entry.getString("team", "")),
                    UUID.fromString(entry.getString("from", "")),
                    UUID.fromString(entry.getString("to", "")),
                    type,
                    parseLong(entry.getString("created_at", "0"), 0L),
                    parseLong(entry.getString("expires_at", "0"), 0L));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static long parseLong(String raw, long fallback) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException | NullPointerException ignored) {
            return fallback;
        }
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
