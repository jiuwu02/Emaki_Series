package emaki.jiuwu.craft.team.domain;

public final class RoleMatrix {

    public static final String ACTION_INVITE = "invite";
    public static final String ACTION_APPROVE = "approve";
    public static final String ACTION_KICK = "kick";
    public static final String ACTION_TRANSFER = "transfer";
    public static final String ACTION_DISBAND = "disband";
    public static final String ACTION_SETTINGS = "settings";
    public static final String ACTION_ROLE_ASSIGN = "role_assign";
    public static final String ACTION_CHAT = "chat";
    public static final String ACTION_TELEPORT = "teleport";
    public static final String ACTION_TELEPORT_HERE = "teleport_here";
    public static final String ACTION_LEAVE = "leave";

    private RoleMatrix() {
    }

    public static boolean can(RoleDef role, String action) {
        return role != null && (role.actions().contains("*") || role.actions().contains(action));
    }

    public static boolean canManage(RoleDef actor, RoleDef target) {
        if (actor == null || target == null) {
            return false;
        }
        return actor.priority() > target.priority();
    }
}
