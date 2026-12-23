package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves what {@link ConfigDocumentation} does with the comments of a {@code config.yml}: the owner's own stay wherever
 * they stand, and what an earlier version of the plugin wrote gives way to the present words. Each test starts the plugin
 * twice, because a second start must find nothing left to do.
 */
class ConfigDocumentationTest {
    private static final List<String> WORLDS = List.of(
            "Per-world mob griefing settings.",
            "true means vanilla behavior is allowed. false means HEL-NoMobGriefing blocks that behavior.");

    @TempDir
    private Path folder;

    @Test
    void theOwnersCommentsStayAtEveryPlace() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder,
                "worlds:\n  Museum:\n    tnt: false\nnote: mine\n", "world");
        server.edit("# HEL-NoMobGriefing configuration\n", "# Our rules, see the forum.\n#\n# HEL-NoMobGriefing configuration\n");
        server.edit("ghast, wither.\n", "ghast, wither.\n\n# Changed in spring.\n#\n# And in autumn.\n");
        server.edit("config-version: 3\n", "config-version: 3 # do not touch\n\n# Ask before you change a world.\n");
        server.edit("  Museum:\n", "  # Nothing may break here.\n  Museum: # opened in May\n");
        server.edit("    tnt: false # Primed TNT block damage and protected entity damage.\n",
                "    # because of the glass roof\n    tnt: false # since the accident\n");
        server.edit("note: mine\n", "note: mine\n# The end.\n");
        String edited = server.disk();

        server.restart();
        assertEquals(edited, server.disk());

        server.nmg("tnt", "enable", "Museum");
        String changed = edited.replace("    tnt: false # since the accident", "    tnt: true # since the accident");
        assertEquals(changed, server.disk());
        server.loadWorld("Fresh");
        assertEquals(changed, server.disk().replaceFirst("  # Settings for world 'Fresh'\\.\n  Fresh:\n(    .*\n)+", ""));
    }

    /** The first published version, 3.1.0, wrote these texts. */
    @Test
    void theWordsOfEarlierVersionsGiveWayAndTheOwnersStay() {
        String file = """
                # HEL-NoMobGriefing configuration
                #
                # Every setting is per world under worlds.<world-name>.
                # true allows the vanilla mob/entity behavior.
                # false blocks only that specific mob/entity behavior in that world.
                #
                # Missing-version legacy configs are overwritten once with the bundled defaults.
                # Versioned configs are upgraded in place without overwriting existing choices.
                # Our rules, see the forum.

                # Config schema version. HEL-NoMobGriefing uses this to add new settings during upgrades.
                # Do not lower this unless you are intentionally forcing a config migration.
                config-version: 3
                # Ask before you change a world.
                # Per-world mob griefing settings.
                # true means vanilla behavior is allowed. false means HEL-NoMobGriefing blocks that behavior.
                # Missing-version legacy configs are overwritten once with the bundled defaults.
                # Versioned configs are upgraded in place without overwriting existing choices.
                worlds:
                  # Settings for world 'world'.
                  # The old town.
                  Museum:
                    creeper: false # Creeper explosion block damage and protected entity damage.
                """;

        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, file, "Museum");

        YamlConfiguration now = GriefingConfigFixture.loaded(server.disk());
        YamlConfiguration bundled = GriefingConfigFixture.loaded(GriefingConfigFixture.bundledFile());
        List<String> header = now.options().getHeader();
        assertEquals("Our rules, see the forum.", header.getLast());
        assertEquals(bundled.options().getHeader(), header.subList(0, header.size() - 1));
        assertEquals(comments(bundled, "config-version"), now.getComments("config-version"));
        assertEquals("Ask before you change a world.", now.getComments("worlds").getFirst());
        assertEquals(WORLDS, now.getComments("worlds").subList(1, 3));
        assertEquals(3, now.getComments("worlds").size());
        assertEquals(List.of("Settings for world 'Museum'.", "The old town."), now.getComments("worlds.Museum"));
        assertEquals(comments(bundled, "ai-tools"), now.getComments("ai-tools"));
        String written = server.disk();
        server.restart();
        assertEquals(written, server.disk());
    }

    /** Without the blank line under it, Bukkit takes the header for a comment on the first name in the file. */
    @Test
    void aHeaderThatLostItsBlankLineIsNotRepeated() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, GriefingConfigFixture.bundledFile(), "world");
        String written = server.disk();
        server.edit("ghast, wither.\n\n", "ghast, wither.\n");

        server.restart();

        assertEquals(written, server.disk());
    }

    private static List<String> comments(YamlConfiguration file, String path) {
        return file.getComments(path).stream().filter(Objects::nonNull).toList();
    }
}
