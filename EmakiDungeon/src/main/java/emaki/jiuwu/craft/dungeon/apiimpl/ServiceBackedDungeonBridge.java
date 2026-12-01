package emaki.jiuwu.craft.dungeon.apiimpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.contract.ApiStatus;
import emaki.jiuwu.craft.dungeon.api.ChallengeId;
import emaki.jiuwu.craft.dungeon.api.DungeonApi;
import emaki.jiuwu.craft.dungeon.api.EditorApi;
import emaki.jiuwu.craft.dungeon.api.EditorSession;
import emaki.jiuwu.craft.dungeon.api.ErrorCodes;
import emaki.jiuwu.craft.dungeon.api.EmakiDungeonApi;
import emaki.jiuwu.craft.dungeon.api.InstanceApi;
import emaki.jiuwu.craft.dungeon.api.InstanceId;
import emaki.jiuwu.craft.dungeon.api.InstanceView;
import emaki.jiuwu.craft.dungeon.api.InviteToken;
import emaki.jiuwu.craft.dungeon.api.PartyApi;
import emaki.jiuwu.craft.dungeon.api.PartyId;
import emaki.jiuwu.craft.dungeon.api.Result;
import emaki.jiuwu.craft.dungeon.api.ScriptApi;
import emaki.jiuwu.craft.dungeon.api.ScriptId;
import emaki.jiuwu.craft.dungeon.api.ScriptTriggerHandler;
import emaki.jiuwu.craft.dungeon.challenge.ChallengeService;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceCoordinator;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.TeamApi;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import java.util.function.Function;

public final class ServiceBackedDungeonBridge implements EmakiDungeonApi.Bridge {

    private final ApiStatus status;
    private final ChallengeService challenge;
    private final InstanceRegistry registry;
    private final InstanceCoordinator coordinator;
    private final Function<String, DungeonConfig> configOf;
    private final ScriptRuntimeManager scriptManager;

    public ServiceBackedDungeonBridge(ApiStatus status,
            ChallengeService challenge,
            InstanceRegistry registry,
            InstanceCoordinator coordinator,
            Function<String, DungeonConfig> configOf,
            ScriptRuntimeManager scriptManager) {
        this.status = status;
        this.challenge = challenge;
        this.registry = registry;
        this.coordinator = coordinator;
        this.configOf = configOf;
        this.scriptManager = scriptManager;
    }

    @Override
    public @NotNull ApiStatus status() {
        return status;
    }

    @Override
    public @NotNull DungeonApi dungeonApi() {
        return new DungeonApi() {
            @Override
            public @NotNull Result<Object> enter(@NotNull Player player, @NotNull String dungeonId) {
                return challenge.apiEnter(player, dungeonId);
            }

            @Override
            public @NotNull List<InstanceView> listInstances() {
                List<InstanceView> views = new ArrayList<>();
                for (DungeonInstance instance : registry.all()) {
                    views.add(viewOf(instance));
                }
                return views;
            }

            @Override
            public @NotNull Optional<InstanceView> getInstance(@NotNull UUID instanceId) {
                DungeonInstance instance = registry.get(instanceId.toString());
                return instance == null ? Optional.empty() : Optional.of(viewOf(instance));
            }
        };
    }

    @Override
    public @NotNull PartyApi partyApi() {
        return new PartyApi() {
            @Override
            public @NotNull Result<PartyId> create(@NotNull UUID player) {
                Player online = Bukkit.getPlayer(player);
                if (online == null) {
                    return Result.err(ErrorCodes.TARGET_OFFLINE, "api.target_offline");
                }
                if (!EmakiTeamApi.available()) {
                    return Result.err(ErrorCodes.DENY_PARTY_INVALID, "api.team_unavailable");
                }
                var created = TeamAccess.createTeam(player, online.getName());
                if (!created.isSuccess()) {
                    return Result.err(mapTeamError(created.code()), "api.party_failed",
                            Map.of("code", String.valueOf(created.code())));
                }
                return Result.ok(new PartyId(String.valueOf(created.value().teamId())));
            }

            @Override
            public @NotNull Result<InviteToken> invite(@NotNull UUID player, @NotNull UUID target) {
                Player actor = Bukkit.getPlayer(player);
                if (actor == null) {
                    return Result.err(ErrorCodes.TARGET_OFFLINE, "api.target_offline");
                }
                if (Bukkit.getPlayer(target) == null) {
                    return Result.err(ErrorCodes.TARGET_OFFLINE, "api.target_offline");
                }
                TeamApi teams = EmakiTeamApi.bridge();
                if (teams == null) {
                    return Result.err(ErrorCodes.DENY_PARTY_INVALID, "api.team_unavailable");
                }
                var invited = teams.invite(player, target);
                if (!invited.isSuccess()) {
                    return Result.err(mapTeamError(invited.code()), "api.party_failed",
                            Map.of("code", String.valueOf(invited.code())));
                }
                return Result.ok(new InviteToken(target.toString()));
            }

            @Override
            public @NotNull Result<Void> kick(@NotNull UUID member) {
                TeamSnapshot team = TeamAccess.of(member);
                if (team.isEmpty()) {
                    return Result.err(ErrorCodes.MEMBER_NOT_FOUND, "api.member_not_found");
                }
                Player leader = Bukkit.getPlayer(team.leaderId());
                if (leader == null) {
                    return Result.err(ErrorCodes.NOT_LEADER, "api.not_leader");
                }
                TeamApi teams = EmakiTeamApi.bridge();
                if (teams == null) {
                    return Result.err(ErrorCodes.DENY_PARTY_INVALID, "api.team_unavailable");
                }
                var kicked = teams.kick(team.leaderId(), member);
                if (!kicked.isSuccess()) {
                    return Result.err(mapTeamError(kicked.code()), "api.party_failed",
                            Map.of("code", String.valueOf(kicked.code())));
                }
                return Result.ok(null);
            }

            @Override
            public @NotNull Result<Void> confirmReady(@NotNull UUID player) {
                Player online = Bukkit.getPlayer(player);
                if (online == null) {
                    return Result.err(ErrorCodes.TARGET_OFFLINE, "api.target_offline");
                }
                TeamSnapshot team = TeamAccess.of(player);
                if (team.isEmpty() || !challenge.hasActiveSession(team.teamId())) {
                    return Result.err(ErrorCodes.CHALLENGE_NOT_ACTIVE, "api.challenge_not_active");
                }
                challenge.readyBy(online);
                return Result.ok(null);
            }
        };
    }

    @Override
    public @NotNull InstanceApi instanceApi() {
        return instanceId -> {
            DungeonInstance instance = registry.get(instanceId.toString());
            if (instance == null) {
                return Result.err(ErrorCodes.INSTANCE_NOT_FOUND, "api.instance_not_found");
            }
            InstanceState state = instance.state();
            if (state == InstanceState.DISPOSING || state == InstanceState.DISPOSED) {
                return Result.err(ErrorCodes.ALREADY_DISPOSING, "api.already_disposing");
            }
            coordinator.dispose(instance.instanceId(), "api_force_stop");
            return Result.ok(null);
        };
    }

    @Override
    public @NotNull ScriptApi scriptApi() {
        return new ScriptApi() {
            @Override
            public @NotNull Result<ScriptId> loadFlowScript(@NotNull String dungeonId,
                    @NotNull String source) {
                if (scriptManager == null) {
                    return Result.err(ErrorCodes.ENGINE_UNAVAILABLE, "api.engine_unavailable");
                }
                if (configOf.apply(dungeonId) == null) {
                    return Result.err(ErrorCodes.DUNGEON_NOT_FOUND, "api.dungeon_not_found",
                            Map.of("dungeon", dungeonId));
                }
                return scriptManager.loadFlowScript(dungeonId, source);
            }

            @Override
            public @NotNull Result<Void> registerTrigger(@NotNull String triggerId,
                    @NotNull String event, @NotNull ScriptTriggerHandler handler) {
                if (scriptManager == null) {
                    return Result.err(ErrorCodes.ENGINE_UNAVAILABLE, "api.engine_unavailable");
                }
                return scriptManager.registerTrigger(triggerId, event, handler);
            }
        };
    }

    @Override
    public @NotNull EditorApi editorApi() {
        return (player, dungeonId) -> {
            if (configOf.apply(dungeonId) == null) {
                return Result.err(ErrorCodes.DUNGEON_NOT_FOUND, "api.dungeon_not_found",
                        Map.of("dungeon", dungeonId));
            }
            return Result.err(ErrorCodes.ENGINE_UNAVAILABLE, "api.engine_unavailable");
        };
    }

    private InstanceView viewOf(DungeonInstance instance) {
        int members = 0;
        if (instance.partyId() != null) {
            members = TeamAccess.byId(instance.partyId()).members().size();
        }
        return new InstanceView(instance.instanceId(), instance.dungeonId(),
                instance.state().name(), members, instance.instanceId());
    }

    private static String mapTeamError(String code) {
        return switch (code) {
            case TeamErrorCodes.ALREADY_IN_TEAM -> ErrorCodes.PARTY_ALREADY_EXISTS;
            case TeamErrorCodes.TEAM_FULL -> ErrorCodes.PARTY_FULL;
            case TeamErrorCodes.NOT_LEADER, TeamErrorCodes.ROLE_DENIED -> ErrorCodes.NOT_LEADER;
            case TeamErrorCodes.NO_PERMISSION -> ErrorCodes.DENY_PERMISSION;
            case TeamErrorCodes.TARGET_OFFLINE, TeamErrorCodes.TARGET_NOT_FOUND,
                    TeamErrorCodes.TARGET_IS_SELF -> ErrorCodes.TARGET_OFFLINE;
            case TeamErrorCodes.NOT_IN_TEAM, TeamErrorCodes.TEAM_NOT_FOUND,
                    TeamErrorCodes.TARGET_NOT_TEAMMATE -> ErrorCodes.MEMBER_NOT_FOUND;
            case TeamErrorCodes.INVITE_PENDING -> ErrorCodes.INVITE_PENDING;
            default -> ErrorCodes.DENY_PARTY_INVALID;
        };
    }
}
