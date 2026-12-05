package emaki.jiuwu.craft.dungeon.team;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyView;

final class BetterTeamsBackend implements TeamBackend {

    static final String ID = "betterteams";

    private static final String TEAM_CLASS = "com.booksaw.betterTeams.Team";
    private static final String TEAM_PLAYER_CLASS = "com.booksaw.betterTeams.TeamPlayer";
    private static final String RANK_CLASS = "com.booksaw.betterTeams.PlayerRank";

    private static final String GAP_CREATE = "create";

    private volatile boolean resolved;
    private Method getTeamByUuid;
    private Method getName;
    private Method getMembers;
    private Method getOnlinePlayers;
    private Method getOfflinePlayers;
    private Method getTeamPlayer;
    private Method teamPlayerRank;
    private Object ownerRank;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return resolve();
    }

    @Override
    public PartyView of(UUID playerId) {
        if (playerId == null || !resolve()) {
            return PartyView.empty();
        }
        OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
        return viewOf(invokeObject(getTeamByUuid, null, playerId));
    }

    @Override
    public PartyView byId(UUID teamId) {
        if (teamId == null || !resolve()) {
            return PartyView.empty();
        }
        return viewOf(invokeObject(getTeamByUuid, null, teamId));
    }

    @Override
    public PartyResult createTeam(UUID leaderId, String baseName) {
        return PartyResult.fail(PartyError.NO_PERMISSION);
    }

    @Override
    public PartyResult invite(UUID actorId, UUID targetId) {
        if (!resolve()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Object team = invokeObject(getTeamByUuid, null, actorId);
        if (team == null) {
            return PartyResult.fail(PartyError.NOT_IN_TEAM);
        }
        if (!isOwner(team, actorId)) {
            return PartyResult.fail(PartyError.NOT_LEADER);
        }
        try {
            Method invite = team.getClass().getMethod("invite", UUID.class);
            invite.invoke(team, targetId);
            return PartyResult.ok(viewOf(team));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
    }

    @Override
    public PartyResult kick(UUID callerId, UUID targetId) {
        if (!resolve()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Object team = invokeObject(getTeamByUuid, null, callerId);
        if (team == null) {
            return PartyResult.fail(PartyError.NOT_IN_TEAM);
        }
        if (!isOwner(team, callerId)) {
            return PartyResult.fail(PartyError.NOT_LEADER);
        }
        Object teamPlayer = invokeObject(getTeamPlayer, team, Bukkit.getOfflinePlayer(targetId));
        if (teamPlayer == null) {
            return PartyResult.fail(PartyError.TARGET_NOT_TEAMMATE);
        }
        try {
            Method remove = team.getClass().getMethod("removePlayer", Class.forName(TEAM_PLAYER_CLASS));
            Object removed = remove.invoke(team, teamPlayer);
            return Boolean.TRUE.equals(removed)
                    ? PartyResult.ok(viewOf(team))
                    : PartyResult.fail(PartyError.INTERNAL_ERROR);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
    }

    @Override
    public PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        if (!resolve()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Object team = invokeObject(getTeamByUuid, null, teamId);
        if (team == null) {
            return PartyResult.fail(PartyError.TEAM_NOT_FOUND);
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        try {
            Method join = team.getClass().getMethod("join", Player.class);
            Object joined = join.invoke(team, player);
            return Boolean.TRUE.equals(joined)
                    ? PartyResult.ok(viewOf(team))
                    : PartyResult.fail(PartyError.TEAM_FULL);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
    }

    @Override
    public PartyResult forceDisband(UUID teamId) {
        if (!resolve()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Object team = invokeObject(getTeamByUuid, null, teamId);
        if (team == null) {
            return PartyResult.fail(PartyError.TEAM_NOT_FOUND);
        }
        try {
            Method disband = team.getClass().getMethod("disband");
            disband.invoke(team);
            return PartyResult.ok();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
    }

    @Override
    public boolean capabilityGap(String capability) {
        return GAP_CREATE.equals(capability);
    }

    @Override
    public void close() {
    }

    private boolean resolve() {
        if (resolved) {
            return getTeamByUuid != null;
        }
        synchronized (this) {
            if (resolved) {
                return getTeamByUuid != null;
            }
            try {
                Class<?> teamClass = Class.forName(TEAM_CLASS);
                Class<?> teamPlayerClass = Class.forName(TEAM_PLAYER_CLASS);
                Class<?> rankClass = Class.forName(RANK_CLASS);
                getTeamByUuid = teamClass.getMethod("getTeam", UUID.class);
                getName = teamClass.getMethod("getName");
                getMembers = teamClass.getMethod("getMembers");
                getTeamPlayer = teamClass.getMethod("getTeamPlayer", OfflinePlayer.class);
                teamPlayerRank = teamPlayerClass.getMethod("getRank");
                ownerRank = rankClass.getField("OWNER").get(null);
                Class<?> component = getMembers.getReturnType();
                getOnlinePlayers = component.getMethod("getOnlinePlayers");
                getOfflinePlayers = component.getMethod("getOfflinePlayers");
            } catch (ReflectiveOperationException | RuntimeException exception) {
                getTeamByUuid = null;
            }
            resolved = true;
            return getTeamByUuid != null;
        }
    }

    private boolean isOwner(Object team, UUID playerId) {
        Object teamPlayer = invokeObject(getTeamPlayer, team, Bukkit.getOfflinePlayer(playerId));
        if (teamPlayer == null) {
            return false;
        }
        Object rank = invokeObject(teamPlayerRank, teamPlayer);
        return rank != null && ownerRank != null && rank == ownerRank;
    }

    private PartyView viewOf(Object team) {
        if (team == null || !resolve()) {
            return PartyView.empty();
        }
        Object component = invokeObject(getMembers, team);
        if (component == null) {
            return PartyView.empty();
        }
        List<PartyView.Member> members = new ArrayList<>();
        UUID leaderId = new UUID(0L, 0L);
        for (Method source : new Method[] { getOnlinePlayers, getOfflinePlayers }) {
            Object list = invokeObject(source, component);
            if (!(list instanceof List<?> raw)) {
                continue;
            }
            for (Object element : raw) {
                UUID id;
                String name;
                if (element instanceof OfflinePlayer offline) {
                    id = offline.getUniqueId();
                    name = offline.getName() == null ? String.valueOf(id) : offline.getName();
                } else if (element instanceof Player online) {
                    id = online.getUniqueId();
                    name = online.getName();
                } else {
                    continue;
                }
                members.add(new PartyView.Member(id, name, 0L));
                if (leaderId.equals(new UUID(0L, 0L)) && isOwner(team, id)) {
                    leaderId = id;
                }
            }
        }
        if (members.isEmpty()) {
            return PartyView.empty();
        }
        String name = String.valueOf(invokeObject(getName, team));
        return new PartyView(teamUuid(name), name, leaderId, 0, members);
    }

    private static UUID teamUuid(String name) {
        return UUID.nameUUIDFromBytes(("betterteams:" + name)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static Object invokeObject(Method method, Object target, Object... args) {
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }
}
