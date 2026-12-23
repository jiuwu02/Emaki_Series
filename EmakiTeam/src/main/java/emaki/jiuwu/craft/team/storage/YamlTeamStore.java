package emaki.jiuwu.craft.team.storage;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class YamlTeamStore implements TeamStore {

    private final Plugin plugin;
    private final MessageAccess messages;
    private final File file;

    public YamlTeamStore(Plugin plugin, MessageAccess messages, File dataFolder) {
        this.plugin = plugin;
        this.messages = messages;
        this.file = new File(dataFolder, "teams.yml");
    }

    @Override
    public String backendId() {
        return "file";
    }

    public File file() {
        return file;
    }

    @Override
    public void loadInto(TeamRegistry registry) {
        if (!file.isFile()) {
            return;
        }
        YamlSection root = YamlFiles.load(file);
        if (root == null || root.isEmpty()) {
            return;
        }
        String version = root.getString("version", "");
        if (!TeamCodec.DATA_VERSION.equals(version)) {
            messages.warning(LogTag.PERSISTENCE, "console.load_version_mismatch",
                    Map.of("file", file.getName(), "version", version));
            return;
        }
        YamlSection teamsSection = root.getSection("teams");
        if (teamsSection != null) {
            for (String key : teamsSection.getKeys(false)) {
                YamlSection entry = teamsSection.getSection(key);
                TeamRecord team = entry == null ? null : TeamCodec.teamFromMap(key, entry);
                if (team == null) {
                    messages.warning(LogTag.PERSISTENCE, "console.record_isolated", Map.of("record", key));
                    continue;
                }
                registry.register(team);
            }
        }
        YamlSection invitesSection = root.getSection("invites");
        if (invitesSection != null) {
            long now = System.currentTimeMillis();
            for (String key : invitesSection.getKeys(false)) {
                YamlSection entry = invitesSection.getSection(key);
                TeamInvite invite = entry == null ? null : TeamCodec.inviteFromMap(key, entry);
                if (invite == null) {
                    messages.warning(LogTag.PERSISTENCE, "console.record_isolated", Map.of("record", key));
                    continue;
                }
                if (invite.isExpired(now)) {
                    continue;
                }
                registry.addInvite(invite);
            }
        }
    }

    @Override
    public boolean saveAll(TeamRegistry registry) {
        Map<String, Object> teams = new LinkedHashMap<>();
        for (TeamRecord team : registry.teams()) {
            teams.put(String.valueOf(team.id()), TeamCodec.teamToMap(team));
        }
        Map<String, Object> invites = new LinkedHashMap<>();
        for (TeamInvite invite : registry.invitesSnapshot()) {
            invites.put(String.valueOf(invite.id()), TeamCodec.inviteToMap(invite));
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("version", TeamCodec.DATA_VERSION);
        values.put("teams", teams);
        values.put("invites", invites);
        try {
            YamlFiles.save(file, values);
            return true;
        } catch (IOException exception) {
            messages.warning(LogTag.PERSISTENCE, "console.save_failed",
                    Map.of("backend", backendId(), "error", String.valueOf(exception.getMessage())));
            return false;
        }
    }
}
