package emaki.jiuwu.craft.team.gui;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.gui.GuiClickContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiCloseContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiSession;
import emaki.jiuwu.craft.corelib.api.gui.GuiSessionHandler;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSettingsView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.TeleportRequestView;

final class TeamGuiHandler implements GuiSessionHandler {

    private final TeamGuiService service;

    TeamGuiHandler(TeamGuiService service) {
        this.service = service;
    }

    @Override
    public void onSlotClick(GuiSession session, GuiClickContext click, GuiTemplate.ResolvedSlot slot) {
        if (session == null || slot == null || slot.definition() == null || session.viewer() == null) {
            return;
        }
        Player player = session.viewer();
        String type = slot.definition().type() == null ? "" : Texts.lower(slot.definition().type());
        switch (session.template().id()) {
            case TeamGuiService.TEMPLATE_MAIN -> onMain(player, type);
            case TeamGuiService.TEMPLATE_MEMBERS -> onMembers(player, session, click, slot, type);
            case TeamGuiService.TEMPLATE_INVITES -> onInvites(player, session, click, slot, type);
            case TeamGuiService.TEMPLATE_SETTINGS -> onSettings(player, type);
            case TeamGuiService.TEMPLATE_TELEPORT -> onTeleport(player, session, click, slot, type);
            case TeamGuiService.TEMPLATE_CONFIRM -> onConfirm(player, session, type);
            default -> {
            }
        }
    }

    @Override
    public void onClose(GuiSession session, GuiCloseContext close) {
        if (session != null && session.viewer() != null) {
            service.onViewClosed(session.viewer().getUniqueId());
        }
    }

    private void onMain(Player player, String type) {
        switch (type) {
            case "members_button" -> service.openMembers(player);
            case "invites_button" -> service.openInvites(player);
            case "settings_button" -> service.openSettings(player);
            case "chat_button" -> service.toggleChat(player);
            case "teleport_button" -> service.openTeleport(player);
            case "leave_button" -> service.openConfirm(player, TeamGuiService.ACTION_LEAVE, List.of());
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void onMembers(Player player, GuiSession session, GuiClickContext click,
            GuiTemplate.ResolvedSlot slot, String type) {
        switch (type) {
            case TeamGuiService.TYPE_MEMBER_ENTRY -> {
                List<TeamMemberView> members = service.memberSnapshot(player.getUniqueId());
                int index = service.entryIndex(session, slot);
                if (members == null || index < 0 || index >= members.size()) {
                    return;
                }
                TeamMemberView target = members.get(index);
                if (target.playerId().equals(player.getUniqueId())) {
                    return;
                }
                if (click.isLeftClick() && !click.isShiftClick()) {
                    service.openConfirm(player, TeamGuiService.ACTION_KICK,
                            List.of(target.playerId().toString()));
                } else if (click.isRightClick()) {
                    service.openConfirm(player, TeamGuiService.ACTION_TRANSFER,
                            List.of(target.playerId().toString()));
                }
            }
            case "prev_page", "page_prev" -> previousPage(session);
            case "next_page", "page_next" -> nextPage(session);
            case "back" -> service.openMain(player);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void onInvites(Player player, GuiSession session, GuiClickContext click,
            GuiTemplate.ResolvedSlot slot, String type) {
        switch (type) {
            case TeamGuiService.TYPE_INVITE_ENTRY -> {
                List<TeamGuiService.InviteEntry> entries = service.inviteSnapshot(player.getUniqueId());
                int index = service.entryIndex(session, slot);
                if (entries == null || index < 0 || index >= entries.size()) {
                    return;
                }
                TeamGuiService.InviteEntry entry = entries.get(index);
                UUID viewer = player.getUniqueId();
                switch (entry.kind()) {
                    case INBOX_INVITE -> {
                        if (click.isLeftClick()) {
                            if (report(player, service.teams().acceptInvite(viewer, entry.invite().from()))) {
                                service.openMain(player);
                            } else {
                                service.refresh(session);
                            }
                        } else if (click.isRightClick()) {
                            if (report(player, service.teams().denyInvite(viewer, entry.invite().from()))) {
                                service.refresh(session);
                            }
                        }
                    }
                    case TEAM_APPLY -> {
                        if (!service.canApprove(player, entry.invite())) {
                            service.messages().send(player, "command.no_permission", Map.of());
                            return;
                        }
                        if (click.isLeftClick()) {
                            if (report(player, service.teams().approveApply(viewer, entry.invite().from()))) {
                                service.refresh(session);
                            }
                        } else if (click.isRightClick()) {
                            if (report(player, service.teams().rejectApply(viewer, entry.invite().from()))) {
                                service.refresh(session);
                            }
                        }
                    }
                    case OUTBOX_INVITE, OUTBOX_APPLY -> {
                        if (click.isLeftClick()) {
                            service.openConfirm(player, TeamGuiService.ACTION_REVOKE_INVITE,
                                    List.of(entry.invite().id().toString()));
                        }
                    }
                    default -> {
                    }
                }
            }
            case "prev_page", "page_prev" -> previousPage(session);
            case "next_page", "page_next" -> nextPage(session);
            case "back" -> service.openMain(player);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void onSettings(Player player, String type) {
        TeamSnapshot snapshot = service.teams().snapshotOf(player.getUniqueId());
        TeamSettingsView settings = service.teams().settingsOf(snapshot.teamId());
        if (settings == null) {
            return;
        }
        switch (type) {
            case "join_mode" -> service.openConfirm(player, TeamGuiService.ACTION_JOIN_MODE,
                    List.of(nextMode(settings.joinMode()).id()));
            case "chat_toggle" -> service.openConfirm(player, TeamGuiService.ACTION_CHAT_ENABLED,
                    List.of(String.valueOf(!settings.chatEnabled())));
            case "bonus_toggle" -> service.openConfirm(player, TeamGuiService.ACTION_BONUS_ENABLED,
                    List.of(String.valueOf(!settings.bonusEnabled())));
            case "display_name" -> {
                service.renameInputs().capture(player.getUniqueId());
                player.closeInventory();
            }
            case "invite_permission" -> service.openConfirm(player, TeamGuiService.ACTION_INVITE_PERMISSION,
                    List.of(String.valueOf(!settings.inviteAll())));
            case "tp_permission" -> service.openConfirm(player, TeamGuiService.ACTION_TP_PERMISSION,
                    List.of(String.valueOf(!settings.teleportAll())));
            case "back" -> service.openMain(player);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void onTeleport(Player player, GuiSession session, GuiClickContext click,
            GuiTemplate.ResolvedSlot slot, String type) {
        UUID viewer = player.getUniqueId();
        TeamGuiService.TeleportView view = service.teleportSnapshot(viewer);
        switch (type) {
            case TeamGuiService.TYPE_TP_TO_ENTRY -> {
                if (!service.config().get().tpa().enabled()) {
                    return;
                }
                List<TeamMemberView> list = view == null ? List.of() : view.toList();
                int index = service.entryIndex(session, slot);
                if (index < 0 || index >= list.size()) {
                    return;
                }
                TeamMemberView target = list.get(index);
                if (target.playerId().equals(viewer)) {
                    return;
                }
                if (report(player, service.teleports().requestTo(viewer, target.playerId()))) {
                    service.refresh(session);
                }
            }
            case TeamGuiService.TYPE_TP_HERE_ENTRY -> {
            }
            case "tp_request_entry" -> {
                List<TeleportRequestView> list = view == null ? List.of() : view.incoming();
                int index = slot.slotIndex();
                if (index < 0 || index >= list.size()) {
                    return;
                }
                TeleportRequestView request = list.get(index);
                if (click.isLeftClick()) {
                    report(player, service.teleports().accept(viewer, request.from()));
                } else if (click.isRightClick()) {
                    report(player, service.teleports().reject(viewer, request.from()));
                }
                service.refresh(session);
            }
            case "tp_outgoing_entry" -> {
                List<TeleportRequestView> list = view == null ? List.of() : view.outgoing();
                int index = slot.slotIndex();
                if (index < 0 || index >= list.size()) {
                    return;
                }
                TeleportRequestView request = list.get(index);
                if (click.isLeftClick()) {
                    if (report(player, service.teleports().cancel(request.requestId(), viewer))) {
                        service.refresh(session);
                    }
                }
            }
            case "tp_here_button" -> {
                if (!service.config().get().tpahere().enabled()) {
                    return;
                }
                service.openConfirm(player, TeamGuiService.ACTION_TPAHERE_BATCH, List.of());
            }
            case "tp_permission" -> {
                TeamSnapshot snapshot = service.teams().snapshotOf(viewer);
                TeamSettingsView settings = service.teams().settingsOf(snapshot.teamId());
                if (settings == null) {
                    return;
                }
                service.openConfirm(player, TeamGuiService.ACTION_TP_PERMISSION,
                        List.of(String.valueOf(!settings.teleportAll())));
            }
            case "prev_page", "page_prev" -> previousPage(session);
            case "next_page", "page_next" -> nextPage(session);
            case "back" -> service.openMain(player);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void onConfirm(Player player, GuiSession session, String type) {
        switch (type) {
            case "confirm" -> service.executeConfirm(session);
            case "cancel" -> player.closeInventory();
            default -> {
            }
        }
    }

    private void previousPage(GuiSession session) {
        int page = service.page(session);
        if (page > 0) {
            service.setPage(session, page - 1);
            service.refresh(session);
        }
    }

    private void nextPage(GuiSession session) {
        int page = service.page(session);
        if (page < service.totalPages(session) - 1) {
            service.setPage(session, page + 1);
            service.refresh(session);
        }
    }

    private boolean report(Player player, Result<?> result) {
        if (!result.isSuccess()) {
            service.messages().send(player, result.messageKey(), result.args());
            return false;
        }
        return true;
    }

    private TeamJoinMode nextMode(TeamJoinMode mode) {
        return switch (mode) {
            case OPEN -> TeamJoinMode.APPLY;
            case APPLY -> TeamJoinMode.INVITE_ONLY;
            default -> TeamJoinMode.OPEN;
        };
    }
}
