package io.github.dragonswithin.nomobgriefing;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * The words that explain {@code config.yml} inside the file: the header, a comment above each section and each world,
 * and one behind each rule, which is {@link ProtectionKey#description()}. The bundled {@code config.yml} repeats them.
 *
 * <p>{@link ConfigSchema} applies them to the whole file when the plugin starts and to a world that it adds later. What
 * the server's owner wrote at the same places stays. Only the plugin's own lines are renewed, and it knows its earlier
 * ones by {@link #EARLIER}. A rule that has any comment behind it keeps that one.
 *
 * <p>Like {@link ConfigSchema} it changes the given {@link FileConfiguration} only and reports whether it did. In
 * Bukkit's lists of comments, null is a blank line and an empty text is a line with nothing but its {@code #}.
 */
final class ConfigDocumentation {
    private static final List<String> HEADER = List.of(
            "HEL-NoMobGriefing configuration",
            "",
            "Every griefing rule is per world under worlds.<world-name>.",
            "true allows the vanilla mob/entity behavior.",
            "false blocks only that specific mob/entity behavior in that world.",
            "",
            "You can edit this file while the server runs. An edit counts from the next start.",
            "If it cannot be read at a start, it is kept as config-damaged-1.yml, and the server log says why.",
            "",
            "Missing worlds and rules are added with their default when the server starts or the world loads.",
            "Existing choices stay as they are, also when config-version is missing or wrong.",
            "The default is true. In the world \"world\" it is false for these rules:",
            ConfigSchema.DEFAULT_DISABLED_IN_WORLD.stream().map(ProtectionKey::configKey).collect(Collectors.joining(", "))
                    + "."
    );
    private static final List<String> VERSION = List.of(
            "Config schema version. HEL-NoMobGriefing sets this, so leave it as it is."
    );
    private static final List<String> WORLDS = List.of(
            "Per-world mob griefing settings.",
            "true means vanilla behavior is allowed. false means HEL-NoMobGriefing blocks that behavior."
    );
    private static final String WORLD = "Settings for world '";
    private static final List<String> AI_TOOLS = List.of(
            "What an AI assistant on this computer may do with this plugin. It connects through this plugin's",
            "jar (README, \"Connect an assistant\") and a private file, ai-tools.sock in this folder. Only the",
            "system account that runs the server can use that file, and it opens no network port. Read when the",
            "server starts.",
            "  off   nothing, and ai-tools.sock does not exist (default)",
            "  read  look at the rules of each world",
            "  full  also change them, as /nmg does; each change is planned first and logged"
    );
    /** What earlier versions wrote here and this one does not. A line that changes above moves to this list. */
    private static final List<String> EARLIER = List.of(
            "Every setting is per world under worlds.<world-name>.",
            "Missing-version legacy configs are overwritten once with the bundled defaults.",
            "Versioned configs are upgraded in place without overwriting existing choices.",
            "Config schema version. HEL-NoMobGriefing uses this to add new settings during upgrades.",
            "Do not lower this unless you are intentionally forcing a config migration."
    );
    private static final Set<String> OURS = Stream.of(HEADER, VERSION, WORLDS, AI_TOOLS, EARLIER)
            .flatMap(List::stream)
            .collect(Collectors.toUnmodifiableSet());

    private ConfigDocumentation() {
    }

    /** Renews the header and the comments above the sections. */
    static boolean apply(FileConfiguration config) {
        List<String> found = config.options().getHeader();
        List<String> header = documented(found, HEADER);
        boolean changed = !header.equals(found);
        if (changed) {
            config.options().setHeader(header);
        }
        changed |= setComments(config, ConfigSchema.CONFIG_VERSION_PATH, VERSION);
        changed |= setComments(config, ConfigSchema.WORLDS_PATH, WORLDS);
        changed |= setComments(config, ConfigSchema.AI_TOOLS_PATH, AI_TOOLS);
        return changed;
    }

    /** Renews the comment above a world and adds the one behind each of its rules that has none. */
    static boolean applyToWorld(FileConfiguration config, String worldName) {
        boolean changed = setComments(config, ConfigSchema.worldPath(worldName), List.of(WORLD + worldName + "'."));
        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            String path = ConfigSchema.path(worldName, key);
            if (config.getInlineComments(path).isEmpty()) {
                config.setInlineComments(path, List.of(key.description()));
                changed = true;
            }
        }
        return changed;
    }

    private static boolean setComments(FileConfiguration config, String path, List<String> documentation) {
        List<String> found = config.getComments(path);
        List<String> comments = documented(found, documentation);
        if (comments.equals(found)) {
            return false;
        }
        config.setComments(path, comments);
        return true;
    }

    /** The comments found at a place, with this documentation where the plugin's lines are now. */
    private static List<String> documented(List<String> found, List<String> documentation) {
        List<String> lines = new ArrayList<>();
        int place = -1;
        for (int index = 0; index < found.size(); index++) {
            if (!isOurs(found, index)) {
                lines.add(found.get(index));
            } else if (place < 0) {
                place = lines.size();
            }
        }
        lines.addAll(Math.max(place, 0), documentation);
        return lines;
    }

    /** Whether the plugin wrote a line. An empty one counts as its own between two others of its own. */
    private static boolean isOurs(List<String> lines, int index) {
        String line = lines.get(index);
        if (!"".equals(line)) {
            return line != null && (OURS.contains(line) || line.startsWith(WORLD));
        }
        int above = index;
        while (above >= 0 && "".equals(lines.get(above))) {
            above--;
        }
        int below = index;
        while (below < lines.size() && "".equals(lines.get(below))) {
            below++;
        }
        return above >= 0 && below < lines.size() && isOurs(lines, above) && isOurs(lines, below);
    }
}
