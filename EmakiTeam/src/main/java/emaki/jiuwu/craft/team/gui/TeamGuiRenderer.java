package emaki.jiuwu.craft.team.gui;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.gui.GuiItemBuilder;
import emaki.jiuwu.craft.corelib.api.gui.GuiRenderer;
import emaki.jiuwu.craft.corelib.api.gui.GuiSession;
import emaki.jiuwu.craft.corelib.api.gui.GuiSlot;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSettingsView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.TeleportDirection;
import emaki.jiuwu.craft.team.api.TeleportRequestView;
import emaki.jiuwu.craft.team.domain.RoleDef;
import emaki.jiuwu.craft.team.domain.TeamInvite;

final class TeamGuiRenderer implements GuiRenderer {

    private final TeamGuiService service;

    TeamGuiRenderer(TeamGuiService service) {
        this.service = service;
    }

    @Override
    public ItemStack render(GuiSession session, GuiTemplate.ResolvedSlot resolvedSlot) {
        if (resolvedSlot == null || resolvedSlot.definition() == null) {
            return null;
        }
        GuiSlot slot = resolvedSlot.definition();
        String type = slot.type() == null ? "" : Texts.lower(slot.type());
        String templateId = session.template().id();
        return switch (templateId) {
            case TeamGuiService.TEMPLATE_MAIN -> renderMain(session, resolvedSlot, slot, type);
            case TeamGuiService.TEMPLATE_MEMBERS -> renderMembers(session, resolvedSlot, slot, type);
            case TeamGuiService.TEMPLATE_INVITES -> renderInvites(session, resolvedSlot, slot, type);
            case TeamGuiService.TEMPLATE_SETTINGS -> renderSettings(session, slot, type);
            case TeamGuiService.TEMPLATE_TELEPORT -> renderTeleport(session, resolvedSlot, slot, type);
            case TeamGuiService.TEMPLATE_CONFIRM -> renderConfirm(session, slot, type);
            default -> null;
        };
    }

    private ItemStack renderMain(GuiSession session, GuiTemplate.ResolvedSlot resolvedSlot, GuiSlot slot, String type) {
        Player player = session.viewer();
        switch (type) {
            case "info" -> {
                TeamSnapshot snapshot = service.teams().snapshotOf(player.getUniqueId());
                TeamSettingsView settings = service.teams().settingsOf(snapshot.teamId());
                Map<String, Object> replacements = baseReplacements(session);
                replacements.put("team", snapshot.name());
                replacements.put("leader", memberName(snapshot, snapshot.leaderId()));
                replacements.put("members", snapshot.members().size());
                replacements.put("max", snapshot.maxMembers() == 0 ? "∞" : snapshot.maxMembers());
                replacements.put("mode", modeDisplay(snapshot.joinMode()));
                replacements.put("display", settings == null || settings.displayName().isEmpty()
                        ? "-" : settings.displayName());
                return build(slot, "paper",
                        message("gui.main_info_name", replacements),
                        List.of(message("gui.main_info_lore_leader", replacements),
                                message("gui.main_info_lore_members", replacements),
                                message("gui.main_info_lore_mode", replacements),
                                message("gui.main_info_lore_display", replacements)),
                        replacements);
            }
            case "member_head" -> {
                TeamSnapshot snapshot = service.teams().snapshotOf(player.getUniqueId());
                List<TeamMemberView> online = new ArrayList<>();
                for (TeamMemberView member : snapshot.members()) {
                    if (member.online()) {
                        online.add(member);
                    }
                }
                int index = resolvedSlot.slotIndex();
                if (index < 0 || index >= online.size()) {
                    return new ItemStack(Material.AIR);
                }
                TeamMemberView member = online.get(index);
                Map<String, Object> replacements = baseReplacements(session);
                replacements.put("player", member.name());
                return head(slot, member.playerId(),
                        message("gui.main_member_name", replacements),
                        List.of(message(member.online()
                                ? "gui.main_member_lore_online" : "gui.main_member_lore_offline", replacements)),
                        replacements);
            }
            case "members_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                return build(slot, "player_head", message("gui.main_members_name", replacements),
                        List.of(message("gui.main_members_lore", replacements)), replacements);
            }
            case "invites_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                return build(slot, "writable_book", message("gui.main_invites_name", replacements),
                        List.of(message("gui.main_invites_lore", replacements)), replacements);
            }
            case "settings_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                return build(slot, "comparator", message("gui.main_settings_name", replacements),
                        List.of(message("gui.main_settings_lore", replacements)), replacements);
            }
            case "chat_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                boolean toggled = service.chat().isToggled(player.getUniqueId());
                replacements.put("state", message(toggled ? "gui.state_on" : "gui.state_off", replacements));
                return build(slot, "oak_sign", message("gui.main_chat_name", replacements),
                        List.of(message("gui.main_chat_lore", replacements)), replacements);
            }
            case "teleport_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                return build(slot, "ender_pearl", message("gui.main_teleport_name", replacements),
                        List.of(message("gui.main_teleport_lore", replacements)), replacements);
            }
            case "leave_button" -> {
                Map<String, Object> replacements = baseReplacements(session);
                return build(slot, "tnt", message("gui.main_leave_name", replacements),
                        List.of(message("gui.main_leave_lore", replacements)), replacements);
            }
            default -> {
                return renderCommon(session, slot, type);
            }
        }
    }

    private ItemStack renderMembers(GuiSession session, GuiTemplate.ResolvedSlot resolvedSlot, GuiSlot slot, String type) {
        if (TeamGuiService.TYPE_MEMBER_ENTRY.equals(type)) {
            List<TeamMemberView> members = service.memberSnapshot(session.viewer().getUniqueId());
            int index = service.entryIndex(session, resolvedSlot);
            if (members == null || index < 0 || index >= members.size()) {
                return new ItemStack(Material.AIR);
            }
            TeamMemberView member = members.get(index);
            Map<String, Object> replacements = baseReplacements(session);
            replacements.put("player", member.name());
            replacements.put("role", roleDisplay(member.roleId()));
            replacements.put("joined", formatTime(member.joinedAt()));
            replacements.put("contribution", member.contribution());
            replacements.put("online", message(member.online()
                    ? "gui.main_member_lore_online" : "gui.main_member_lore_offline", replacements));
            return head(slot, member.playerId(),
                    message("gui.member_name", replacements),
                    List.of(message("gui.member_lore_role", replacements),
                            message("gui.member_lore_joined", replacements),
                            message("gui.member_lore_contribution", replacements),
                            message("gui.member_lore_online", replacements),
                            message("gui.member_lore_actions", replacements)),
                    replacements);
        }
        return renderCommon(session, slot, type);
    }

    private ItemStack renderInvites(GuiSession session, GuiTemplate.ResolvedSlot resolvedSlot, GuiSlot slot, String type) {
        if (TeamGuiService.TYPE_INVITE_ENTRY.equals(type)) {
            List<TeamGuiService.InviteEntry> entries = service.inviteSnapshot(session.viewer().getUniqueId());
            int index = service.entryIndex(session, resolvedSlot);
            if (entries == null || index < 0 || index >= entries.size()) {
                return new ItemStack(Material.AIR);
            }
            TeamGuiService.InviteEntry entry = entries.get(index);
            TeamInvite invite = entry.invite();
            Map<String, Object> replacements = baseReplacements(session);
            replacements.put("player", nameOf(invite.from()));
            replacements.put("team", teamName(invite.teamId()));
            replacements.put("remain", remainSeconds(invite.expiresAt()));
            String kindKey = switch (entry.kind()) {
                case INBOX_INVITE -> "gui.kind_invite";
                case TEAM_APPLY -> "gui.kind_apply";
                case OUTBOX_INVITE -> "gui.kind_outbox_invite";
                case OUTBOX_APPLY -> "gui.kind_outbox_apply";
            };
            String actionsKey = switch (entry.kind()) {
                case INBOX_INVITE -> "gui.invite_lore_actions_inbox";
                case TEAM_APPLY -> "gui.invite_lore_actions_apply";
                default -> "gui.invite_lore_actions_outbox";
            };
            replacements.put("kind", message(kindKey, replacements));
            return build(slot, "paper",
                    message("gui.invite_name", replacements),
                    List.of(message("gui.invite_lore_team", replacements),
                            message("gui.invite_lore_kind", replacements),
                            message("gui.invite_lore_remain", replacements),
                            message(actionsKey, replacements)),
                    replacements);
        }
        return renderCommon(session, slot, type);
    }

    private ItemStack renderSettings(GuiSession session, GuiSlot slot, String type) {
        Player player = session.viewer();
        TeamSnapshot snapshot = service.teams().snapshotOf(player.getUniqueId());
        TeamSettingsView settings = service.teams().settingsOf(snapshot.teamId());
        if (settings == null) {
            return new ItemStack(Material.AIR);
        }
        Map<String, Object> replacements = baseReplacements(session);
        switch (type) {
            case "join_mode" -> {
                replacements.put("mode", modeDisplay(settings.joinMode()));
                replacements.put("next", modeDisplay(nextMode(settings.joinMode())));
                return build(slot, "compass", message("gui.settings_join_mode_name", replacements),
                        List.of(message("gui.settings_join_mode_lore", replacements),
                                message("gui.settings_toggle_lore", replacements)), replacements);
            }
            case "chat_toggle" -> {
                replacements.put("state", message(settings.chatEnabled()
                        ? "gui.state_on" : "gui.state_off", replacements));
                return build(slot, "oak_sign", message("gui.settings_chat_name", replacements),
                        List.of(message("gui.settings_toggle_lore", replacements)), replacements);
            }
            case "bonus_toggle" -> {
                replacements.put("state", message(settings.bonusEnabled()
                        ? "gui.state_on" : "gui.state_off", replacements));
                return build(slot, "experience_bottle", message("gui.settings_bonus_name", replacements),
                        List.of(message("gui.settings_toggle_lore", replacements)), replacements);
            }
            case "display_name" -> {
                replacements.put("display", settings.displayName().isEmpty() ? "-" : settings.displayName());
                return build(slot, "name_tag", message("gui.settings_display_name_name", replacements),
                        List.of(message("gui.settings_display_name_lore", replacements)), replacements);
            }
            case "invite_permission" -> {
                if (!isLeader(player, snapshot)) {
                    return new ItemStack(Material.AIR);
                }
                replacements.put("value", message(settings.inviteAll()
                        ? "gui.value_all" : "gui.value_leader", replacements));
                return build(slot, "writable_book", message("gui.settings_invite_permission_name", replacements),
                        List.of(message("gui.settings_toggle_lore", replacements)), replacements);
            }
            case "tp_permission" -> {
                if (!isLeader(player, snapshot)) {
                    return new ItemStack(Material.AIR);
                }
                replacements.put("value", message(settings.teleportAll()
                        ? "gui.value_all" : "gui.value_leader", replacements));
                return build(slot, "ender_pearl", message("gui.settings_tp_permission_name", replacements),
                        List.of(message("gui.settings_toggle_lore", replacements)), replacements);
            }
            default -> {
                return renderCommon(session, slot, type);
            }
        }
    }

    private ItemStack renderTeleport(GuiSession session, GuiTemplate.ResolvedSlot resolvedSlot, GuiSlot slot, String type) {
        Player player = session.viewer();
        TeamGuiService.TeleportView view = service.teleportSnapshot(player.getUniqueId());
        Map<String, Object> replacements = baseReplacements(session);
        switch (type) {
            case "info" -> {
                replacements.put("state_tpa", message(service.config().get().tpa().enabled()
                        ? "gui.state_on" : "gui.state_off", replacements));
                replacements.put("state_tpahere", message(service.config().get().tpahere().enabled()
                        ? "gui.state_on" : "gui.state_off", replacements));
                return build(slot, "paper", message("gui.teleport_info_name", replacements),
                        List.of(message("gui.teleport_info_lore_tpa", replacements),
                                message("gui.teleport_info_lore_tpahere", replacements)), replacements);
            }
            case TeamGuiService.TYPE_TP_TO_ENTRY -> {
                if (!service.config().get().tpa().enabled()) {
                    return new ItemStack(Material.AIR);
                }
                int index = service.entryIndex(session, resolvedSlot);
                List<TeamMemberView> list = view == null ? List.of() : view.toList();
                if (index < 0 || index >= list.size()) {
                    return new ItemStack(Material.AIR);
                }
                TeamMemberView member = list.get(index);
                replacements.put("player", member.name());
                return head(slot, member.playerId(), message("gui.teleport_to_name", replacements),
                        List.of(message("gui.teleport_to_lore", replacements)), replacements);
            }
            case TeamGuiService.TYPE_TP_HERE_ENTRY -> {
                if (!service.config().get().tpahere().enabled()) {
                    return new ItemStack(Material.AIR);
                }
                int index = service.entryIndex(session, resolvedSlot);
                List<TeamMemberView> list = view == null ? List.of() : view.hereList();
                if (index < 0 || index >= list.size()) {
                    return new ItemStack(Material.AIR);
                }
                TeamMemberView member = list.get(index);
                replacements.put("player", member.name());
                return head(slot, member.playerId(), message("gui.teleport_here_name", replacements),
                        List.of(message("gui.teleport_here_lore", replacements)), replacements);
            }
            case "tp_request_entry" -> {
                List<TeleportRequestView> list = view == null ? List.of() : view.incoming();
                int index = resolvedSlot.slotIndex();
                if (index < 0 || index >= list.size()) {
                    return new ItemStack(Material.AIR);
                }
                TeleportRequestView request = list.get(index);
                replacements.put("player", nameOf(request.from()));
                replacements.put("kind", message(request.direction() == TeleportDirection.TO
                        ? "gui.tp_kind_to" : "gui.tp_kind_here", replacements));
                replacements.put("remain", remainSeconds(request.expiresAt()));
                return build(slot, "compass", message("gui.teleport_request_name", replacements),
                        List.of(message("gui.teleport_request_lore_kind", replacements),
                                message("gui.teleport_request_lore_remain", replacements),
                                message("gui.teleport_request_lore_actions", replacements)), replacements);
            }
            case "tp_outgoing_entry" -> {
                List<TeleportRequestView> list = view == null ? List.of() : view.outgoing();
                int index = resolvedSlot.slotIndex();
                if (index < 0 || index >= list.size()) {
                    return new ItemStack(Material.AIR);
                }
                TeleportRequestView request = list.get(index);
                replacements.put("player", nameOf(request.to()));
                replacements.put("remain", remainSeconds(request.expiresAt()));
                return build(slot, "clock", message("gui.teleport_outgoing_name", replacements),
                        List.of(message("gui.teleport_outgoing_lore_remain", replacements),
                                message("gui.teleport_outgoing_lore_actions", replacements)), replacements);
            }
            case "tp_here_button" -> {
                if (!service.config().get().tpahere().enabled()) {
                    return new ItemStack(Material.AIR);
                }
                return build(slot, "ender_pearl", message("gui.teleport_here_button_name", replacements),
                        List.of(message("gui.teleport_here_button_lore", replacements)), replacements);
            }
            case "tp_permission" -> {
                TeamSnapshot snapshot = service.teams().snapshotOf(player.getUniqueId());
                TeamSettingsView settings = service.teams().settingsOf(snapshot.teamId());
                if (!isLeader(player, snapshot) || settings == null) {
                    return new ItemStack(Material.AIR);
                }
                replacements.put("value", message(settings.teleportAll()
                        ? "gui.value_all" : "gui.value_leader", replacements));
                return build(slot, "tripwire_hook", message("gui.teleport_permission_name", replacements),
                        List.of(message("gui.teleport_permission_lore", replacements)), replacements);
            }
            default -> {
                return renderCommon(session, slot, type);
            }
        }
    }

    private ItemStack renderConfirm(GuiSession session, GuiSlot slot, String type) {
        Map<String, Object> replacements = new LinkedHashMap<>(session.replacements());
        switch (type) {
            case "info" -> {
                replacements.put("action", Texts.toStringSafe(session.replacements().get("confirm_action")));
                replacements.put("count", Texts.toStringSafe(session.replacements().get("confirm_count")));
                replacements.put("target", Texts.toStringSafe(session.replacements().get("confirm_target")));
                return build(slot, "paper", message("gui.confirm_info_name", replacements),
                        List.of(message("gui.confirm_lore_action", replacements),
                                message("gui.confirm_lore_target", replacements),
                                message("gui.confirm_lore_count", replacements),
                                message("gui.confirm_lore_warning", replacements),
                                message("gui.confirm_lore_confirm", replacements)), replacements);
            }
            case "confirm" -> {
                return build(slot, "emerald", message("gui.confirm_button_confirm_name", replacements),
                        List.of(message("gui.confirm_button_confirm_lore", replacements)), replacements);
            }
            case "cancel" -> {
                return build(slot, "barrier", message("gui.confirm_button_cancel_name", replacements),
                        List.of(message("gui.confirm_button_cancel_lore", replacements)), replacements);
            }
            default -> {
                return null;
            }
        }
    }

    private ItemStack renderCommon(GuiSession session, GuiSlot slot, String type) {
        Map<String, Object> replacements = baseReplacements(session);
        switch (type) {
            case "page_info" -> {
                return build(slot, "book", message("gui.page_info_name", replacements),
                        List.of(message("gui.page_info_lore", replacements)), replacements);
            }
            case "prev_page", "page_prev" -> {
                return build(slot, "arrow", message("gui.prev_name", replacements),
                        List.of(message("gui.prev_lore", replacements)), replacements);
            }
            case "next_page", "page_next" -> {
                return build(slot, "arrow", message("gui.next_name", replacements),
                        List.of(message("gui.next_lore", replacements)), replacements);
            }
            case "back" -> {
                return build(slot, "arrow", message("gui.back_name", replacements),
                        List.of(message("gui.back_lore", replacements)), replacements);
            }
            case "close" -> {
                return build(slot, "barrier", message("gui.close_name", replacements),
                        List.of(), replacements);
            }
            default -> {
                return null;
            }
        }
    }

    private Map<String, Object> baseReplacements(GuiSession session) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        Object page = session.replacements().get("page");
        Object totalPages = session.replacements().get("total_pages");
        Object count = session.replacements().get("count");
        replacements.put("page", page == null ? 1 : page);
        replacements.put("current_page", page == null ? 1 : page);
        replacements.put("total_pages", totalPages == null ? 1 : totalPages);
        replacements.put("count", count == null ? 0 : count);
        return replacements;
    }

    private ItemStack build(GuiSlot slot, String fallbackItem, String fallbackName,
            List<String> fallbackLore, Map<String, ?> replacements) {
        return GuiItemBuilder.build(slot, fallbackItem, fallbackName,
                fallbackLore == null ? List.of() : fallbackLore,
                replacements == null ? Map.of() : replacements,
                service.guiService().configuredItemService());
    }

    private ItemStack head(GuiSlot slot, UUID owner, String fallbackName,
            List<String> fallbackLore, Map<String, ?> replacements) {
        ItemStack item = build(slot, "player_head", fallbackName, fallbackLore, replacements);
        if (item.getItemMeta() instanceof SkullMeta skull && owner != null) {
            skull.setOwningPlayer(Bukkit.getOfflinePlayer(owner));
            item.setItemMeta(skull);
        }
        return item;
    }

    private String message(String key, Map<String, ?> replacements) {
        return service.messages().message(key, replacements);
    }

    private String memberName(TeamSnapshot snapshot, UUID playerId) {
        for (TeamMemberView member : snapshot.members()) {
            if (member.playerId().equals(playerId)) {
                return member.name();
            }
        }
        return nameOf(playerId);
    }

    private String nameOf(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        return player == null ? String.valueOf(playerId) : player.getName();
    }

    private String teamName(UUID teamId) {
        var team = service.teams().registry().team(teamId);
        return team == null ? "" : team.name();
    }

    private String roleDisplay(String roleId) {
        RoleDef role = service.config().get().team().roles().byId(roleId);
        return role == null ? roleId : role.display();
    }

    private String modeDisplay(TeamJoinMode mode) {
        if (mode == null) {
            return "-";
        }
        return switch (mode) {
            case OPEN -> message("gui.mode_open", Map.of());
            case APPLY -> message("gui.mode_apply", Map.of());
            case INVITE_ONLY -> message("gui.mode_invite_only", Map.of());
        };
    }

    private TeamJoinMode nextMode(TeamJoinMode mode) {
        return switch (mode) {
            case OPEN -> TeamJoinMode.APPLY;
            case APPLY -> TeamJoinMode.INVITE_ONLY;
            default -> TeamJoinMode.OPEN;
        };
    }

    private boolean isLeader(Player player, TeamSnapshot snapshot) {
        return snapshot.leaderId().equals(player.getUniqueId());
    }

    private String formatTime(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(millis));
    }

    private long remainSeconds(long expiresAt) {
        return Math.max(0, (expiresAt - System.currentTimeMillis()) / 1000);
    }
}
