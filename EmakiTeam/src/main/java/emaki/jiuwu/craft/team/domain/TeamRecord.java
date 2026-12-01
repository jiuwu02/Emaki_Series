package emaki.jiuwu.craft.team.domain;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import emaki.jiuwu.craft.team.api.TeamJoinMode;

public final class TeamRecord {

    private final UUID id;
    private String name;
    private String normalizedName;
    private String displayName;
    private final long createdAt;
    private UUID leaderId;
    private int maxMembers;
    private TeamJoinMode joinMode;
    private boolean inviteAll;
    private boolean teleportAll;
    private boolean chatEnabled;
    private boolean bonusEnabled;
    private String sourceRef;
    private long version;
    private final Map<UUID, TeamMember> members = new LinkedHashMap<>();

    public TeamRecord(UUID id, String name, String normalizedName, long createdAt,
            UUID leaderId, int maxMembers, TeamJoinMode joinMode) {
        this.id = id;
        this.name = name;
        this.normalizedName = normalizedName;
        this.createdAt = createdAt;
        this.leaderId = leaderId;
        this.maxMembers = maxMembers;
        this.joinMode = joinMode;
        this.displayName = "";
        this.chatEnabled = true;
        this.bonusEnabled = true;
        this.sourceRef = "";
    }

    public String displayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName == null ? "" : displayName;
    }

    public boolean chatEnabled() {
        return chatEnabled;
    }

    public void setChatEnabled(boolean chatEnabled) {
        this.chatEnabled = chatEnabled;
    }

    public boolean bonusEnabled() {
        return bonusEnabled;
    }

    public void setBonusEnabled(boolean bonusEnabled) {
        this.bonusEnabled = bonusEnabled;
    }

    public String sourceRef() {
        return sourceRef;
    }

    public void setSourceRef(String sourceRef) {
        this.sourceRef = sourceRef == null ? "" : sourceRef;
    }

    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void rename(String name, String normalizedName) {
        this.name = name;
        this.normalizedName = normalizedName;
    }

    public String normalizedName() {
        return normalizedName;
    }

    public long createdAt() {
        return createdAt;
    }

    public UUID leaderId() {
        return leaderId;
    }

    public void setLeaderId(UUID leaderId) {
        this.leaderId = leaderId;
    }

    public int maxMembers() {
        return maxMembers;
    }

    public void setMaxMembers(int maxMembers) {
        this.maxMembers = maxMembers;
    }

    public TeamJoinMode joinMode() {
        return joinMode;
    }

    public void setJoinMode(TeamJoinMode joinMode) {
        this.joinMode = joinMode;
    }

    public boolean inviteAll() {
        return inviteAll;
    }

    public void setInviteAll(boolean inviteAll) {
        this.inviteAll = inviteAll;
    }

    public boolean teleportAll() {
        return teleportAll;
    }

    public void setTeleportAll(boolean teleportAll) {
        this.teleportAll = teleportAll;
    }

    public long version() {
        return version;
    }

    public void setVersion(long version) {
        this.version = version;
    }

    public void bumpVersion() {
        version++;
    }

    public void addMember(TeamMember member) {
        members.put(member.playerId(), member);
    }

    public boolean removeMember(UUID playerId) {
        return members.remove(playerId) != null;
    }

    public TeamMember member(UUID playerId) {
        return members.get(playerId);
    }

    public boolean contains(UUID playerId) {
        return members.containsKey(playerId);
    }

    public Collection<TeamMember> members() {
        return members.values();
    }

    public int size() {
        return members.size();
    }

    public boolean isLeader(UUID playerId) {
        return leaderId.equals(playerId);
    }
}
