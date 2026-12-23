package emaki.jiuwu.craft.corelib.api.language;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/** Public language access contract shared by Emaki modules. */
public interface LanguageAccess {

    /** Loads bundled and external language files, returning the number of loaded languages. */
    int load();

    /** Selects a loaded language. */
    boolean setLanguage(String language);

    /** Reads one raw language value, including fallback lookup. */
    Object getValue(String key);

    /** Resolves one language message without replacements. */
    String getMessage(String key);

    /** Resolves one language message with template replacements. */
    String getMessage(String key, Map<String, ?> replacements);

    /** Reads one nested language section, or {@code null} when the value is not a section. */
    YamlSection getSection(String key);

    /** Returns the currently selected language code. */
    String currentLanguage();
}
