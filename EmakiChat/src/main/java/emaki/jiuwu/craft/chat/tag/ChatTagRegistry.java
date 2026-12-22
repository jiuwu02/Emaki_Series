package emaki.jiuwu.craft.chat.tag;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Level;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.Context;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import emaki.jiuwu.craft.chat.api.tag.ChatTagContext;
import emaki.jiuwu.craft.chat.api.tag.ChatTagRegistration;
import emaki.jiuwu.craft.chat.api.tag.ChatTagResolver;
import emaki.jiuwu.craft.chat.api.tag.ChatTagService;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;

public final class ChatTagRegistry implements ChatTagService {
    private static final Pattern TAG_PATTERN = Pattern.compile("<([A-Za-z0-9_:/-]+)>");
    private static final String MESSAGE_TAG = "emaki_message";

    private final Plugin plugin;
    private final ConcurrentMap<String, Entry> entries = new ConcurrentHashMap<>();

    public ChatTagRegistry(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public void registerBuiltins() {
        register(plugin, "mainhand", context -> itemComponent(context.sender().getInventory().getItemInMainHand()));
        register(plugin, "offhand", context -> itemComponent(context.sender().getInventory().getItemInOffHand()));
        register(plugin, "helmet", context -> itemComponent(context.sender().getInventory().getHelmet()));
        register(plugin, "chestplate", context -> itemComponent(context.sender().getInventory().getChestplate()));
        register(plugin, "leggings", context -> itemComponent(context.sender().getInventory().getLeggings()));
        register(plugin, "boots", context -> itemComponent(context.sender().getInventory().getBoots()));
    }

    @Override
    public ChatTagRegistration register(Plugin owner, String tag, ChatTagResolver resolver) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(resolver, "resolver");
        String normalized = normalizeTag(tag);
        if (!isValidTag(normalized) || MESSAGE_TAG.equals(normalized)) {
            throw new IllegalArgumentException("非法聊天标签: " + tag);
        }
        Entry entry = new Entry(owner, resolver);
        synchronized (entries) {
            if (entries.putIfAbsent(normalized, entry) != null) {
                throw new IllegalArgumentException("聊天标签已注册: " + normalized);
            }
        }
        return new RegistrationImpl(normalized, entry);
    }

    @Override
    public void clearOwner(Plugin owner) {
        if (owner == null) {
            return;
        }
        entries.entrySet().removeIf(entry -> entry.getValue().owner() == owner);
    }

    @Override
    public Component render(Player sender, String template, String message) {
        Objects.requireNonNull(sender, "sender");
        Map<String, Entry> snapshot = new HashMap<>(entries);
        Component messageComponent = deserialize(sender, restoreRegisteredTags(message, snapshot), snapshot, Map.of());
        String filled = normalizeAliases(template == null ? "" : template)
                .replace("%player%", MiniMessages.escape(sender.getName()))
                .replace("%message%", "<" + MESSAGE_TAG + ">");
        return deserialize(sender, filled, snapshot, Map.of(MESSAGE_TAG, messageComponent));
    }

    private Component deserialize(Player sender, String text, Map<String, Entry> snapshot,
            Map<String, Component> inserted) {
        try {
            Component result = MiniMessage.miniMessage().deserialize(text == null ? "" : text,
                    TagResolver.resolver(TagResolver.standard(), new DynamicResolver(sender, snapshot, inserted)));
            if (MiniMessages.defaultNoItalic()) {
                result = result.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
            }
            return result;
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.FINE, "聊天标签渲染失败, 已回退为纯文本", exception);
            return Component.text(text == null ? "" : text);
        }
    }

    private static String restoreRegisteredTags(String input, Map<String, Entry> snapshot) {
        String normalized = normalizeKnownTokens(input == null ? "" : input, snapshot);
        String escaped = MiniMessage.miniMessage().escapeTags(normalized);
        for (String tag : snapshot.keySet()) {
            escaped = escaped.replace("\\<" + tag + ">", "<" + tag + ">");
        }
        return escaped;
    }

    private static String normalizeKnownTokens(String input, Map<String, Entry> snapshot) {
        Matcher matcher = TAG_PATTERN.matcher(input);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String normalized = normalizeTag(matcher.group(1));
            String replacement = snapshot.containsKey(normalized) ? "<" + normalized + ">" : matcher.group(0);
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String normalizeAliases(String input) {
        return input.replace("<hand/mainhand>", "<mainhand>")
                .replace("<hand/offhand>", "<offhand>")
                .replace("<head>", "<helmet>")
                .replace("<chest>", "<chestplate>")
                .replace("<legs>", "<leggings>")
                .replace("<accessory/", "<accessory:");
    }

    private static String normalizeTag(String tag) {
        String normalized = tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("hand/mainhand")) return "mainhand";
        if (normalized.equals("hand/offhand")) return "offhand";
        if (normalized.equals("head")) return "helmet";
        if (normalized.equals("chest")) return "chestplate";
        if (normalized.equals("legs")) return "leggings";
        if (normalized.startsWith("accessory/")) return "accessory:" + normalized.substring(10);
        return normalized;
    }

    private static boolean isValidTag(String tag) {
        return tag.matches("[a-z0-9_-]+(?::[a-z0-9_-]+)?");
    }

    private static Component itemComponent(ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return Component.text("〈空〉");
        }
        ItemStack snapshot = item.clone();
        return snapshot.effectiveName().hoverEvent(snapshot.asHoverEvent(showItem -> showItem));
    }

    private record Entry(Plugin owner, ChatTagResolver resolver) {
    }

    private final class RegistrationImpl implements ChatTagRegistration {
        private final String tag;
        private final Entry entry;

        private RegistrationImpl(String tag, Entry entry) {
            this.tag = tag;
            this.entry = entry;
        }

        @Override
        public String tag() {
            return tag;
        }

        @Override
        public void close() {
            entries.remove(tag, entry);
        }
    }

    private static final class DynamicResolver implements TagResolver {
        private final Player sender;
        private final Map<String, Entry> entries;
        private final Map<String, Component> inserted;

        private DynamicResolver(Player sender, Map<String, Entry> entries, Map<String, Component> inserted) {
            this.sender = sender;
            this.entries = entries;
            this.inserted = inserted;
        }

        @Override
        public boolean has(String name) {
            String normalized = name.toLowerCase(Locale.ROOT);
            return inserted.containsKey(normalized) || entries.containsKey(normalized)
                    || entries.keySet().stream().anyMatch(key -> key.startsWith(normalized + ":"));
        }

        @Override
        public Tag resolve(String name, ArgumentQueue arguments, Context context) {
            String normalized = name.toLowerCase(Locale.ROOT);
            if (arguments.hasNext()) {
                normalized = normalizeTag(normalized + ":" + arguments.pop().value());
            }
            Component insertedComponent = inserted.get(normalized);
            if (insertedComponent != null) {
                return Tag.selfClosingInserting(insertedComponent);
            }
            Entry entry = entries.get(normalized);
            if (entry == null) {
                return null;
            }
            try {
                Component component = entry.resolver().resolve(new ChatTagContext(sender, normalized));
                return Tag.selfClosingInserting(component == null ? Component.empty() : component);
            } catch (RuntimeException exception) {
                return Tag.selfClosingInserting(Component.text("〈空〉"));
            }
        }
    }
}