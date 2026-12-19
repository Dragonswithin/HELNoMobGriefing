package io.github.dragonswithin.nomobgriefing;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Owns the {@code config.yml} layout and migrations: {@code config-version} plus per-world boolean rules
 * under {@code worlds.<world>.<rule>}, where {@code true} allows the vanilla behavior.
 *
 * <p>A config without an integer version is treated as legacy and overwritten once with the bundled
 * defaults; versioned configs are upgraded in place, adding missing rules without changing existing
 * values and removing keys obsoleted before version {@link #CURRENT_VERSION}. Defaults allow every rule
 * except the six rules disabled in {@code world}. It also rewrites the header and comments. It
 * mutates the given {@link FileConfiguration} and reports changes; {@link GriefingConfig} saves them.
 */
final class ConfigSchema {
    static final int CURRENT_VERSION = 3;
    private static final String CONFIG_VERSION_PATH = "config-version";
    private static final String WORLDS_PATH = "worlds";
    private static final List<String> DEFAULT_WORLD_NAMES = List.of(
            "world",
            "world_nether",
            "world_the_end"
    );
    private static final Set<ProtectionKey> DEFAULT_DISABLED_IN_WORLD = EnumSet.of(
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

    static boolean upgrade(FileConfiguration config, Iterable<String> loadedWorldNames) {
        boolean changed = false;
        config.options().parseComments(true);

        if (!config.isInt(CONFIG_VERSION_PATH)) {
            overwriteLegacyConfig(config, loadedWorldNames);
            changed = true;
        }

        int existingVersion = config.getInt(CONFIG_VERSION_PATH, 0);
        if (existingVersion < 3) {
            changed |= removeObsoleteKeys(config);
        }

        changed |= ensureConfiguredWorldsHaveDefaults(config);
        for (String worldName : loadedWorldNames) {
            changed |= ensureWorld(config, worldName);
        }

        if (config.getInt(CONFIG_VERSION_PATH, 0) < CURRENT_VERSION) {
            config.set(CONFIG_VERSION_PATH, CURRENT_VERSION);
            changed = true;
        }

        changed |= applyDocumentation(config);
        return changed;
    }

    static boolean ensureWorld(FileConfiguration config, String worldName) {
        boolean changed = false;
        String worldPath = worldPath(worldName);
        if (!config.isConfigurationSection(worldPath)) {
            config.createSection(worldPath);
            changed = true;
        }

        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            String path = path(worldName, key);
            if (!config.contains(path)) {
                config.set(path, defaultValue(worldName, key));
                changed = true;
            }
        }

        changed |= applyDocumentation(config);
        return changed;
    }

    static String path(String worldName, ProtectionKey key) {
        return worldPath(worldName) + "." + key.configKey();
    }

    static String worldPath(String worldName) {
        return WORLDS_PATH + "." + worldName;
    }

    static List<String> configuredWorldNames(FileConfiguration config) {
        ConfigurationSection worlds = config.getConfigurationSection(WORLDS_PATH);
        if (worlds == null) {
            return List.of();
        }
        return List.copyOf(worlds.getKeys(false));
    }

    private static void overwriteLegacyConfig(FileConfiguration config, Iterable<String> loadedWorldNames) {
        List<String> topLevelKeys = new ArrayList<>(config.getKeys(false));
        for (String topLevelKey : topLevelKeys) {
            config.set(topLevelKey, null);
        }

        config.set(CONFIG_VERSION_PATH, CURRENT_VERSION);
        config.createSection(WORLDS_PATH);

        Set<String> worldNames = new LinkedHashSet<>(DEFAULT_WORLD_NAMES);
        for (String worldName : loadedWorldNames) {
            worldNames.add(worldName);
        }
        for (String worldName : worldNames) {
            ensureWorld(config, worldName);
        }
    }

    private static boolean ensureConfiguredWorldsHaveDefaults(FileConfiguration config) {
        ConfigurationSection worlds = config.getConfigurationSection(WORLDS_PATH);
        if (worlds == null) {
            config.createSection(WORLDS_PATH);
            return true;
        }

        boolean changed = false;
        Set<String> worldNames = worlds.getKeys(false);
        for (String worldName : worldNames) {
            changed |= ensureWorld(config, worldName);
        }
        return changed;
    }

    private static boolean removeObsoleteKeys(FileConfiguration config) {
        ConfigurationSection worlds = config.getConfigurationSection(WORLDS_PATH);
        if (worlds == null) {
            return false;
        }

        boolean changed = false;
        for (String worldName : worlds.getKeys(false)) {
            for (String obsoleteKey : OBSOLETE_KEYS) {
                String path = worldPath(worldName) + "." + obsoleteKey;
                if (config.contains(path)) {
                    config.set(path, null);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static boolean defaultValue(String worldName, ProtectionKey key) {
        return !"world".equals(worldName) || !DEFAULT_DISABLED_IN_WORLD.contains(key);
    }

    private static boolean applyDocumentation(FileConfiguration config) {
        boolean changed = false;
        changed |= setHeader(config);
        changed |= setComments(config, CONFIG_VERSION_PATH, List.of(
                "Config schema version. HEL-NoMobGriefing uses this to add new settings during upgrades.",
                "Do not lower this unless you are intentionally forcing a config migration."
        ));
        changed |= setComments(config, WORLDS_PATH, List.of(
                "Per-world mob griefing settings.",
                "true means vanilla behavior is allowed. false means HEL-NoMobGriefing blocks that behavior.",
                "Missing-version legacy configs are overwritten once with the bundled defaults.",
                "Versioned configs are upgraded in place without overwriting existing choices."
        ));

        ConfigurationSection worlds = config.getConfigurationSection(WORLDS_PATH);
        if (worlds == null) {
            return changed;
        }

        for (String worldName : worlds.getKeys(false)) {
            changed |= setComments(config, worldPath(worldName), List.of(
                    "Settings for world '" + worldName + "'."
            ));
            for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
                changed |= setInlineComments(config, path(worldName, key), List.of(key.description()));
            }
        }
        return changed;
    }

    private static boolean setHeader(FileConfiguration config) {
        List<String> header = List.of(
                "HEL-NoMobGriefing configuration",
                "",
                "Every setting is per world under worlds.<world-name>.",
                "true allows the vanilla mob/entity behavior.",
                "false blocks only that specific mob/entity behavior in that world.",
                "",
                "Missing-version legacy configs are overwritten once with the bundled defaults.",
                "Versioned configs are upgraded in place without overwriting existing choices."
        );
        if (header.equals(config.options().getHeader())) {
            return false;
        }
        config.options().setHeader(header);
        return true;
    }

    private static boolean setComments(FileConfiguration config, String path, List<String> comments) {
        if (comments.equals(config.getComments(path))) {
            return false;
        }
        config.setComments(path, comments);
        return true;
    }

    private static boolean setInlineComments(FileConfiguration config, String path, List<String> comments) {
        if (comments.equals(config.getInlineComments(path))) {
            return false;
        }
        config.setInlineComments(path, comments);
        return true;
    }
}
