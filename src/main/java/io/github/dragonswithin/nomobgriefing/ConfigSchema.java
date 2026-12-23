package io.github.dragonswithin.nomobgriefing;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Owns the {@code config.yml} layout and migrations: {@code config-version}, per-world boolean rules
 * under {@code worlds.<world>.<rule>}, where {@code true} allows the vanilla behavior, and what the AI
 * tools may do, {@code ai-tools.access}. {@link ConfigDocumentation} owns the comments.
 *
 * <p>A world stands in the file under its name as the server has it, also with dots, such as {@code my.world}.
 * Bukkit would take that name for a path. So every path here has {@link #SEPARATOR} between its names, and
 * {@link ConfigFile} tells Bukkit so before it reads a text. {@link DottedNames} sorts out the names with dots that
 * stand elsewhere, which earlier versions and owners write.
 *
 * <p>Every start upgrades the server's file in place, whatever its version: it adds missing worlds and
 * rules with their default and the access {@code off}, keeps existing values, and removes keys obsoleted
 * before version {@link #CURRENT_VERSION}. A version that is missing or no whole number counts as 0. A
 * world that loads later is added the same way. Defaults allow every rule except the six rules
 * disabled in {@code world}.
 *
 * <p>Every method that changes something changes the given {@link FileConfiguration} only, and reports
 * whether it did. While the server runs, {@link GriefingConfig} applies a change to the settings in force
 * and {@link ConfigFile} applies it to the file as it is then, with the edits of the server's owner. So
 * {@link #ensureWorld} and {@link #setRule} touch nothing beside what they name.
 */
final class ConfigSchema {
    static final int CURRENT_VERSION = 3;
    /** Stands between the names in a path. No world's name holds it, because the name of a folder cannot. */
    static final char SEPARATOR = '\0';
    static final String CONFIG_VERSION_PATH = "config-version";
    static final String WORLDS_PATH = "worlds";
    static final String AI_TOOLS_PATH = "ai-tools";
    private static final String AI_TOOLS_ACCESS_PATH = AI_TOOLS_PATH + SEPARATOR + "access";
    static final Set<ProtectionKey> DEFAULT_DISABLED_IN_WORLD = EnumSet.of(
            ProtectionKey.CREEPER,
            ProtectionKey.DOOR,
            ProtectionKey.ENDER_DRAGON,
            ProtectionKey.ENDERMAN,
            ProtectionKey.GHAST,
            ProtectionKey.WITHER
    );
    private static final List<String> OBSOLETE_KEYS = List.of("coppergolem");

    private ConfigSchema() {
    }

    static boolean upgrade(FileConfiguration config, Collection<String> loadedWorldNames) {
        config.options().parseComments(true).pathSeparator(SEPARATOR);

        boolean changed = DottedNames.settle(config, loadedWorldNames);
        if (version(config) < 3) {
            changed |= removeObsoleteKeys(config);
        }

        changed |= ensureAiToolsAccess(config);
        changed |= ensureConfiguredWorldsHaveDefaults(config);
        for (String worldName : loadedWorldNames) {
            changed |= ensureWorld(config, worldName);
        }

        if (version(config) < CURRENT_VERSION) {
            config.set(CONFIG_VERSION_PATH, CURRENT_VERSION);
            changed = true;
        }

        changed |= ConfigDocumentation.apply(config);
        return changed;
    }

    /** Adds what is missing of a world: its section and every rule without a value, each with its comment. */
    static boolean ensureWorld(FileConfiguration config, String worldName) {
        boolean changed = false;
        String worldPath = worldPath(worldName);
        if (!(config.get(worldPath, null) instanceof ConfigurationSection)) {
            config.createSection(worldPath);
            changed = true;
        }

        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            String path = path(worldName, key);
            if (!config.isSet(path)) {
                config.set(path, defaultValue(worldName, key));
                changed = true;
            }
        }

        changed |= ConfigDocumentation.applyToWorld(config, worldName);
        return changed;
    }

    /** Sets one rule and nothing else. */
    static boolean setRule(FileConfiguration config, String worldName, ProtectionKey key, boolean allowed) {
        String path = path(worldName, key);
        if (Boolean.valueOf(allowed).equals(config.get(path, null))) {
            return false;
        }
        config.set(path, allowed);
        return true;
    }

    static String path(String worldName, ProtectionKey key) {
        return worldPath(worldName) + SEPARATOR + key.configKey();
    }

    static String worldPath(String worldName) {
        return WORLDS_PATH + SEPARATOR + worldName;
    }

    /** The version in the server's own file, or 0 when that is missing or no whole number, such as {@code '3'} in quotes. */
    static int version(FileConfiguration config) {
        return config.get(CONFIG_VERSION_PATH, null) instanceof Integer version ? version : 0;
    }

    /** What the server's own file says at {@code ai-tools.access}, or null. {@code tools.ToolAccess} decides what it means. */
    static Object aiToolsAccess(FileConfiguration config) {
        return config.get(AI_TOOLS_ACCESS_PATH, null);
    }

    /** The worlds with a section. A value that an owner keeps beside these sections, such as a note, is no world. */
    static List<String> configuredWorldNames(FileConfiguration config) {
        ConfigurationSection worlds = config.getConfigurationSection(WORLDS_PATH);
        if (worlds == null) {
            return List.of();
        }
        return worlds.getKeys(false).stream().filter(worlds::isConfigurationSection).toList();
    }

    private static boolean ensureConfiguredWorldsHaveDefaults(FileConfiguration config) {
        if (config.getConfigurationSection(WORLDS_PATH) == null) {
            config.createSection(WORLDS_PATH);
            return true;
        }

        boolean changed = false;
        for (String worldName : configuredWorldNames(config)) {
            changed |= ensureWorld(config, worldName);
        }
        return changed;
    }

    /**
     * Adds the access {@code off} where the server's file has none. YAML reads an {@code off} without quotes as
     * false, which would be saved as that word, so it becomes {@code off} again. Any other value stays.
     */
    private static boolean ensureAiToolsAccess(FileConfiguration config) {
        Object section = config.get(AI_TOOLS_PATH, null);
        Object access = aiToolsAccess(config);
        if (section != null && !(section instanceof ConfigurationSection) || access != null && !Boolean.FALSE.equals(access)) {
            return false;
        }
        config.set(AI_TOOLS_ACCESS_PATH, "off");
        return true;
    }

    private static boolean removeObsoleteKeys(FileConfiguration config) {
        boolean changed = false;
        for (String worldName : configuredWorldNames(config)) {
            for (String obsoleteKey : OBSOLETE_KEYS) {
                String path = worldPath(worldName) + SEPARATOR + obsoleteKey;
                if (config.isSet(path)) {
                    config.set(path, null);
                    changed = true;
                }
            }
        }
        return changed;
    }

    static boolean defaultValue(String worldName, ProtectionKey key) {
        return !"world".equals(worldName) || !DEFAULT_DISABLED_IN_WORLD.contains(key);
    }
}
