package io.github.dragonswithin.nomobgriefing;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Owns the {@code config.yml} layout and migrations: {@code config-version} plus per-world boolean rules
 * under {@code worlds.<world>.<rule>}, where {@code true} allows the vanilla behavior.
 *
 * <p>Every start upgrades the server's file in place, whatever its version: it adds missing worlds and
 * rules with their default, keeps existing values, and removes keys obsoleted before version
 * {@link #CURRENT_VERSION}. A version that is missing or no whole number counts as 0. A world that loads
 * later is added the same way. Defaults allow every rule except the six rules disabled in {@code world}.
 * It also rewrites the header and comments, which the bundled {@code config.yml} repeats. It mutates the
 * given {@link FileConfiguration} and reports changes; {@link GriefingConfig} saves them.
 *
 * <p>A server attaches the bundled {@code config.yml} as defaults, and {@code contains},
 * {@code isConfigurationSection} and {@code isInt} answer from those too. Code that asks what the
 * server's own file says therefore uses {@code isSet} or a {@code get} with a null default.
 */
final class ConfigSchema {
    static final int CURRENT_VERSION = 3;
    private static final String CONFIG_VERSION_PATH = "config-version";
    private static final String WORLDS_PATH = "worlds";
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

        if (version(config) < 3) {
            changed |= removeObsoleteKeys(config);
        }

        changed |= ensureConfiguredWorldsHaveDefaults(config);
        for (String worldName : loadedWorldNames) {
            changed |= ensureWorld(config, worldName);
        }

        if (version(config) < CURRENT_VERSION) {
            config.set(CONFIG_VERSION_PATH, CURRENT_VERSION);
            changed = true;
        }

        changed |= applyDocumentation(config);
        return changed;
    }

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

    /** The version in the server's own file, or 0 when that is missing or no whole number, such as {@code '3'} in quotes. */
    private static int version(FileConfiguration config) {
        return config.get(CONFIG_VERSION_PATH, null) instanceof Integer version ? version : 0;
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
                if (config.isSet(path)) {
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
                "Config schema version. HEL-NoMobGriefing sets this, so leave it as it is."
        ));
        changed |= setComments(config, WORLDS_PATH, List.of(
                "Per-world mob griefing settings.",
                "true means vanilla behavior is allowed. false means HEL-NoMobGriefing blocks that behavior."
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
                "Missing worlds and rules are added with their default when the server starts or the world loads.",
                "Existing choices stay as they are, also when config-version is missing or wrong.",
                "The default is true. In the world \"world\" it is false for these rules:",
                DEFAULT_DISABLED_IN_WORLD.stream().map(ProtectionKey::configKey).collect(Collectors.joining(", ")) + "."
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
