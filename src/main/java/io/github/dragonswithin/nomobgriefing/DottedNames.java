package io.github.dragonswithin.nomobgriefing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Decides what a name with dots in {@code config.yml} means. Bukkit takes each one for a path. That is right for a setting
 * in one line, such as {@code ai-tools.access: read}, and wrong for a world that is called {@code my.world}. So
 * {@link ConfigFile} reads every name as it stands, and {@link #settle} puts both where {@link ConfigSchema} looks for them.
 *
 * <p>Versions before 3.2.0 left all names to Bukkit, so the rules of {@code my.world} stood in a section {@code world} inside
 * a section {@code my}. The next start did not find them there and gave {@code my} the default rules, as if it were a world.
 * Now {@code my.world} gets one section under its full name. {@code my} goes when no loaded world has that name and nobody
 * has changed anything in it. If such a world exists after all, it gets the same rules again as soon as it loads. Bukkit
 * skips an empty part of a path, so the rules of {@code a..b} come back as those of {@code a.b}.
 *
 * <p>The plugin itself writes a setting only in its place. What stands elsewhere is therefore from an old file or from the
 * owner's latest edit, and it replaces what is in that place. Comments move along.
 *
 * <p>{@link ConfigSchema#upgrade} applies this at a start. {@link GriefingConfig} also applies it to the file as it finds it
 * later, because the owner can edit it or put back an old one while the server runs. It changes the given settings only.
 */
final class DottedNames {
    private DottedNames() {
    }

    /**
     * Puts every world and every setting whose name has dots in its place.
     *
     * @param config settings whose paths use {@link ConfigSchema#SEPARATOR}
     * @param loadedWorldNames the worlds that exist for sure
     * @return whether one was elsewhere
     */
    static boolean settle(FileConfiguration config, Collection<String> loadedWorldNames) {
        boolean changed = false;
        ConfigurationSection worlds = config.getConfigurationSection(ConfigSchema.WORLDS_PATH);
        if (worlds != null) {
            for (String name : worlds.getKeys(false)) {
                if (worlds.get(name, null) instanceof ConfigurationSection section) {
                    List<String> found = moveOut(section, "", name + ".", config);
                    if (!found.isEmpty() && !loadedWorldNames.contains(name) && isUntouched(section, name)) {
                        section.getKeys(false).forEach(rule -> section.set(rule, null));
                        move(worlds, name, config, ConfigSchema.worldPath(found.getFirst()));
                    }
                    changed |= !found.isEmpty();
                }
            }
            changed |= !moveLines(worlds, "", "", config).isEmpty();
        }
        // The lines at the top come last, because they are newer than a world that an earlier version has split.
        changed |= !moveOut(config, ConfigSchema.WORLDS_PATH + ".", "", config).isEmpty();
        String aiTools = ConfigSchema.AI_TOOLS_PATH + ".";
        for (String name : config.getKeys(false)) {
            if (name.startsWith(aiTools) && name.length() > aiTools.length()) {
                String setting = name.substring(aiTools.length());
                move(config, name, config, ConfigSchema.AI_TOOLS_PATH + ConfigSchema.SEPARATOR + setting);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Moves the worlds and the rules in one line that a section holds to their place.
     *
     * @param start what the names of these entries begin with, and what is no part of a world's name
     * @param prefix the part of the world's name that leads to this section, with its dot
     * @return the full names of the worlds
     */
    private static List<String> moveOut(ConfigurationSection section, String start, String prefix, FileConfiguration config) {
        List<String> found = new ArrayList<>();
        for (String name : section.getKeys(false)) {
            if (name.startsWith(start) && section.get(name, null) instanceof ConfigurationSection inner) {
                String world = prefix + name.substring(start.length());
                List<String> further = moveOut(inner, "", world + ".", config);
                if (holdsRules(inner) && !world.isEmpty()) {
                    move(section, name, config, ConfigSchema.worldPath(world));
                    found.add(world);
                } else if (!further.isEmpty() && inner.getKeys(false).isEmpty()) {
                    move(section, name, config, ConfigSchema.worldPath(further.getFirst()));
                }
                found.addAll(further);
            }
        }
        found.addAll(moveLines(section, start, prefix, config));
        return found;
    }

    /** Does the same for the rules only, such as {@code my.world.creeper: false}. */
    private static List<String> moveLines(ConfigurationSection section, String start, String prefix, FileConfiguration config) {
        List<String> found = new ArrayList<>();
        for (String name : section.getKeys(false)) {
            int dot = name.lastIndexOf('.');
            ProtectionKey rule = rule(name.substring(dot + 1)).orElse(null);
            if (rule != null && dot > start.length() && name.startsWith(start) && !section.isConfigurationSection(name)) {
                String world = prefix + name.substring(start.length(), dot);
                move(section, name, config, ConfigSchema.path(world, rule));
                found.add(world);
            }
        }
        return found;
    }

    /** Tells a world from any other section that an owner may keep in the file. */
    private static boolean holdsRules(ConfigurationSection section) {
        return section.getKeys(false).stream()
                .anyMatch(name -> rule(name).isPresent() && section.get(name, null) instanceof Boolean);
    }

    /** Whether a section holds nothing but what the plugin itself gives a world of this name. */
    private static boolean isUntouched(ConfigurationSection section, String worldName) {
        return section.getKeys(false).stream().allMatch(name -> {
            ProtectionKey rule = rule(name).orElse(null);
            return rule != null
                    && Objects.equals(section.get(name, null), ConfigSchema.defaultValue(worldName, rule))
                    && section.getComments(name).stream().allMatch(Objects::isNull)
                    && List.of(rule.description()).containsAll(section.getInlineComments(name));
        });
    }

    private static Optional<ProtectionKey> rule(String name) {
        return ProtectionKey.fromConfigKey(name).filter(rule -> rule.configKey().equals(name));
    }

    /** Moves a value with its comments. Of a section it moves each value, so what only the new place holds stays there. */
    private static void move(ConfigurationSection from, String name, ConfigurationSection to, String path) {
        List<String> comments = new ArrayList<>(from.getComments(name));
        if (from.get(name, null) instanceof ConfigurationSection section) {
            ConfigurationSection there = to.getConfigurationSection(path);
            ConfigurationSection place = there == null ? to.createSection(path) : there;
            section.getKeys(false).forEach(each -> move(section, each, place, each));
            comments.addAll(from.getInlineComments(name));
        } else {
            to.set(path, from.get(name, null));
            if (!from.getInlineComments(name).isEmpty()) {
                to.setInlineComments(path, from.getInlineComments(name));
            }
        }
        comments.addAll(to.getComments(path));
        to.setComments(path, comments);
        from.set(name, null);
    }
}
