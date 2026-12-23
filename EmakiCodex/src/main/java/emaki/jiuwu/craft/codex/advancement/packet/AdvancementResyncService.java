package emaki.jiuwu.craft.codex.advancement.packet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.advancements.Advancement;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementDisplay;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementHolder;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAdvancements;

import io.github.retrooper.packetevents.util.SpigotConversionUtil;

import emaki.jiuwu.craft.codex.advancement.AdvancementRegistrar;
import emaki.jiuwu.craft.codex.advancement.model.AdvancementDefinition;
import emaki.jiuwu.craft.codex.advancement.model.AdvancementFrame;
import emaki.jiuwu.craft.codex.advancement.model.AdvancementPage;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.codex.log.CodexLogTag;

import net.kyori.adventure.text.Component;
import java.util.Map;

public final class AdvancementResyncService {

    private final JavaPlugin plugin;
    private final AdvancementRegistrar registrar;
    private final ItemSourceAccess itemSourceService;
    private final EmakiScheduling scheduling;
    private final ThreadOwnership threadOwnership;

    public AdvancementResyncService(JavaPlugin plugin,
            AdvancementRegistrar registrar,
            ItemSourceAccess itemSourceService,
            EmakiScheduling scheduling,
            ThreadOwnership threadOwnership) {
        this.plugin = plugin;
        this.registrar = registrar;
        this.itemSourceService = itemSourceService;
        this.scheduling = scheduling;
        this.threadOwnership = threadOwnership;
    }

    public CompletableFuture<Integer> resyncAllAsync() {
        List<AdvancementHolder> holders = buildHolders();
        if (holders.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        List<Player> players = List.copyOf(Bukkit.getOnlinePlayers());
        if (players.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        List<CompletableFuture<Boolean>> futures = new ArrayList<>(players.size());
        for (Player player : players) {
            futures.add(resyncAsync(player, holders));
        }
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(_ -> {
                    int sent = 0;
                    for (CompletableFuture<Boolean> future : futures) {
                        if (Boolean.TRUE.equals(future.getNow(false))) {
                            sent++;
                        }
                    }
                    return sent;
                });
    }

    public boolean resync(Player player) {
        List<AdvancementHolder> holders = buildHolders();
        return !holders.isEmpty() && sendTo(player, holders);
    }

    private CompletableFuture<Boolean> resyncAsync(Player player, List<AdvancementHolder> holders) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        if (player == null || !player.isOnline()) {
            future.complete(false);
            return future;
        }
        Runnable operation = () -> future.complete(sendTo(player, holders));
        try {
            if (threadOwnership != null && threadOwnership.isEntityOwned(player)) {
                operation.run();
                return future;
            }
            var scheduled = scheduling.runForEntity(plugin, player, operation,
                    () -> future.complete(false));
            if (scheduled == null || scheduled.cancelled()) {
                future.complete(false);
            }
        } catch (Throwable throwable) {
            LogTags.send(plugin, CodexLogTag.PACKET, Level.WARNING, "packet.advancement_resync_schedule_failed", Map.of("player", player.getName(), "error", throwable.getMessage()));
            future.complete(false);
        }
        return future;
    }

    private boolean sendTo(Player player, List<AdvancementHolder> holders) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        try {
            WrapperPlayServerUpdateAdvancements packet = new WrapperPlayServerUpdateAdvancements(
                    false, holders, Collections.emptySet(), Collections.emptyMap(), true);
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
            return true;
        } catch (Throwable throwable) {
            LogTags.send(plugin, CodexLogTag.PACKET, Level.WARNING, "packet.advancement_resync_failed", Map.of("player", player.getName(), "error", throwable.getMessage()));
            return false;
        }
    }

    private List<AdvancementHolder> buildHolders() {
        List<AdvancementHolder> holders = new ArrayList<>();
        for (AdvancementRegistrar.RegisteredNode node : registrar.registeredNodes()) {
            try {
                holders.add(buildHolder(node));
            } catch (Throwable throwable) {
                LogTags.send(plugin, CodexLogTag.PACKET, Level.FINE, "packet.advancement_holder_skipped", Map.of("holder", node.key(), "error", throwable.getMessage()));
            }
        }
        return holders;
    }

    private AdvancementHolder buildHolder(AdvancementRegistrar.RegisteredNode node) {
        AdvancementDefinition definition = node.definition();
        AdvancementPage page = node.page();

        ResourceLocation background = definition.isRoot() && page != null && Texts.isNotBlank(page.background())
                ? new ResourceLocation(page.background()) : null;

        AdvancementDisplay display = new AdvancementDisplay(
                textComponent(definition.title()),
                textComponent(definition.description()),
                resolveIcon(definition.icon()),
                frameType(definition.frame()),
                background,
                definition.showToast(),
                definition.hidden(),
                (float) definition.x(),
                (float) definition.y());

        ResourceLocation parent = Texts.isBlank(node.parentKey()) ? null : new ResourceLocation(node.parentKey());
        List<List<String>> requirements = List.of(List.of(AdvancementDefinition.CRITERION));
        Advancement advancement = new Advancement(parent, display, requirements, false);
        return new AdvancementHolder(new ResourceLocation(node.key().toString()), advancement);
    }

    private com.github.retrooper.packetevents.protocol.item.ItemStack resolveIcon(String iconShorthand) {
        ItemStack bukkitIcon = null;
        if (Texts.isNotBlank(iconShorthand) && itemSourceService != null) {
            ItemSourceRef source = ItemSourceUtil.parse(iconShorthand);
            if (source != null) {
                ItemStack created = itemSourceService.createItem(source, 1);
                if (created != null && !created.getType().isAir()) {
                    bukkitIcon = created;
                }
            }
        }
        if (bukkitIcon == null) {
            bukkitIcon = new ItemStack(Material.BOOK);
        }
        return SpigotConversionUtil.fromBukkitItemStack(bukkitIcon);
    }

    private AdvancementType frameType(AdvancementFrame frame) {
        if (frame == null) {
            return AdvancementType.TASK;
        }

        return switch (frame) {
            case GOAL -> AdvancementType.GOAL;
            case CHALLENGE -> AdvancementType.CHALLENGE;
            default -> AdvancementType.TASK;
        };
    }

    private Component textComponent(String miniMessage) {
        return MiniMessages.parse(miniMessage == null ? "" : miniMessage);
    }
}
