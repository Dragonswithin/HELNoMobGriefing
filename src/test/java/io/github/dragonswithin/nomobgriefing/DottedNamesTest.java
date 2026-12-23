package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Proves what {@link DottedNames} makes of a {@code config.yml} in which a world with a dot in its name is split, as versions
 * before 3.2.0 did it, or in which a setting stands in one line with its whole path. That such a world keeps its rules from
 * then on is proved in {@link GriefingConfigTest}.
 */
class DottedNamesTest {
    /** The world {@code my.world} in such a file, with two of the 22 rules. The world {@code my} does not exist. */
    private static final String SPLIT = """
            config-version: 3
            worlds:
              # Settings for world 'my'.
              my:
                world:
                  creeper: false
                  sheep: true
                creeper: true # Creeper explosion block damage and protected entity damage.
                sheep: true # Sheep grass eating.
            """;

    @TempDir
    private Path folder;

    /** The repaired file is the same as on a server where the name was never split. */
    @ParameterizedTest
    @CsvSource({"my.world, true", "my.world, false", "a.b.c, true", "a.b.c, false", "1.20.4, true", "my.tnt, true"})
    void aSplitWorldIsOneAgainAndTheInventedOneIsGone(String world, boolean loaded) {
        GriefingConfigFixture neverSplit = GriefingConfigFixture.startedIn(folder.resolve("other"),
                "config-version: 3\nworlds: {}\n", "world", world);
        neverSplit.nmg("creeper", "disable", world);

        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, splitBefore(world),
                loaded ? new String[] {"world", world} : new String[] {"world"});

        assertEquals(neverSplit.inForce(), server.inForce());
        assertFalse(server.config().isAllowed(world, ProtectionKey.CREEPER));
        assertEquals(neverSplit.disk(), server.disk());
        server.restart();
        assertEquals(neverSplit.inForce(), server.inForce());
        assertEquals(neverSplit.disk(), server.disk());
    }

    /** Not even a comment is missing here, so the split name is all that this start has to write. */
    @Test
    void aSplitNameAloneIsAReasonToWriteTheFile() {
        String complete = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "my.world").disk();
        String split = complete.replace("\n    ", "\n      ").replace("\n  my.world:\n", "\n  my:\n    world:\n");
        assertNotEquals(complete, split);

        assertEquals(complete, GriefingConfigFixture.startedIn(folder, split, "my.world").disk());
    }

    @Test
    void aFirstPartThatIsAWorldStaysWhereItIs() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, SPLIT, "my", "my.world");

        assertEquals(List.of("my", "my.world"), worldsInTheFileOf(server));
        assertTrue(server.config().isAllowed("my", ProtectionKey.CREEPER));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
    }

    /** Nobody can tell then whether that world exists, and what somebody wrote is never dropped. */
    @ParameterizedTest
    @ValueSource(strings = {
            "    sheep: false # Sheep grass eating.\n",
            "    sheep: true # Ask first.\n",
            "    # Ask first.\n    sheep: true # Sheep grass eating.\n",
            "    sheep: true # Sheep grass eating.\n    note: mine\n",
            "    sheep: true # Sheep grass eating.\n    BLAZE: true\n"
    })
    void aFirstPartThatSomebodyChangedStays(String changed) {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder,
                SPLIT.replace("    sheep: true # Sheep grass eating.\n", changed), "my.world");

        assertTrue(server.disk().contains(changed), server::disk);
        assertEquals(List.of("my", "my.world"), worldsInTheFileOf(server));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
    }

    @Test
    void whatTheOwnerWroteAtTheWorldMovesWithIt() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, """
                config-version: 3
                worlds:
                  # The old town.
                  # Settings for world 'my'.
                  my: # Ask first.
                    # Built in spring.
                    world: # No holes!
                      # Never change this one.
                      creeper: false # Not even once.
                      note: mine
                      builders:
                        first: me
                """, "my.world");

        assertTrue(server.disk().contains("""
                worlds:
                  # The old town.
                  # Settings for world 'my.world'.
                  # Ask first.
                  # Built in spring.
                  # No holes!
                  my.world:
                    # Never change this one.
                    creeper: false # Not even once.
                    note: mine
                    builders:
                      first: me
                    blaze: true # Blaze fireball block ignition.
                """), server::disk);
        assertEquals(List.of("my.world"), worldsInTheFileOf(server));
    }

    /** The owner copies a part of an old file into the new one. */
    @Test
    void whatIsAddedInTheOldLayoutCounts() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder,
                SPLIT + "  my.world:\n    creeper: true\n    tnt: false\n", "my.world");

        assertEquals(List.of("my.world"), worldsInTheFileOf(server));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.TNT));
    }

    /** The plugin names its settings like that, for example in {@code explain}, and Bukkit understands such a line. */
    @ParameterizedTest
    @ValueSource(strings = {
            "worlds.my.world.tnt: false\n",
            "worlds.my.world:\n  tnt: false\n",
            "worlds.my:\n  world:\n    tnt: false\n",
            "  my.world.tnt: false\n",
            "  my:\n    world.tnt: false\n"
    })
    void aRuleInOneLineCountsAndGoesToItsWorld(String line) {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder,
                "config-version: 3\nworlds:\n  my.world:\n    creeper: false\n    tnt: true # Until the opening.\n",
                "world", "my.world");
        String before = server.disk();
        server.nmg("tnt", "disable", "my.world");
        String expected = server.disk();

        server.write(line.startsWith(" ") ? before.replace("\nworlds:\n", "\nworlds:\n" + line) : before + line);
        server.restart();

        assertFalse(server.config().isAllowed("my.world", ProtectionKey.TNT));
        assertEquals(expected, server.disk());
    }

    @Test
    void aRuleInOneLineIsNewerThanASplitWorld() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder,
                "worlds.my.world.creeper: true\n" + SPLIT, "my.world");

        assertTrue(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
        assertEquals(List.of("my.world"), worldsInTheFileOf(server));
    }

    /** The first line is the rule {@code tnt} in the world {@code my}. */
    @Test
    void aRuleInOneLineIsNotTakenForAWorldOfThatName() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, """
                config-version: 3
                worlds.my.tnt: false
                worlds.my.tnt.sheep: false
                worlds:
                  my.tnt:
                    creeper: false
                """, "my", "my.tnt");

        assertFalse(server.config().isAllowed("my", ProtectionKey.TNT));
        assertFalse(server.config().isAllowed("my.tnt", ProtectionKey.SHEEP));
        assertFalse(server.config().isAllowed("my.tnt", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("my.tnt", ProtectionKey.TNT));
    }

    @Test
    void theAccessInOneLineCountsAndKeepsItsComments() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "world");
        String before = server.disk();

        server.write(before + "# Sam asked for it.\nai-tools.access: read # Since May.\n");
        server.restart();

        assertEquals("read", server.config().getAiToolsAccess());
        assertEquals(before.replace("  access: 'off'\n", "  # Sam asked for it.\n  access: read # Since May.\n"),
                server.disk());
    }

    @Test
    void whatIsNeitherAWorldNorASettingStaysAsItIs() {
        String notes = """
                worlds.:
                  creeper: false
                ai-tools.: mine
                see.forum: mine
                worlds:
                  note: mine
                  my.note: mine
                  .creeper: false
                  Museum:
                    creeper: false
                    reasons:
                      creeper: the glass roof
                      visitors:
                        tnt: too loud
                      others: {}
                """;
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n" + notes, "Museum");

        assertEquals(List.of("Museum"), server.config().getKnownWorldNames());
        for (String line : notes.lines().toList()) {
            assertTrue(server.disk().contains("\n" + line), line);
        }
    }

    /** The owner takes a file from before the update out of a backup. */
    @Test
    void anOldFileThatComesBackWhileTheServerRunsCountsToo() throws Exception {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "my.world");
        server.write(SPLIT);

        assertEquals(Optional.of(false), server.config().readSaved("my.world", ProtectionKey.CREEPER));
        server.nmg("creeper", "disable", "my.world");
        assertEquals(SPLIT, server.disk(), "It says so already.");
        server.nmg("sheep", "disable", "my.world");

        server.restart();
        assertEquals(List.of("my.world"), worldsInTheFileOf(server));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.SHEEP));
    }

    @Test
    void aWorldThatLoadsFindsItsRulesInAnOldFileThatCameBack() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "world");
        server.write(SPLIT);

        server.loadWorld("my.world");

        assertEquals(List.of("my.world"), worldsInTheFileOf(server));
        server.restart();
        assertFalse(server.config().isAllowed("my.world", ProtectionKey.CREEPER));
    }

    private static List<String> worldsInTheFileOf(GriefingConfigFixture server) {
        return ConfigSchema.configuredWorldNames(GriefingConfigFixture.loadedAsOnServer(server.disk()));
    }

    /**
     * What version 3.1.0 left after {@code /nmg creeper disable <world>} and a restart, made as it did: Bukkit takes the
     * dots for a path, and the first part of the name counts as a world.
     */
    private static String splitBefore(String world) {
        YamlConfiguration file = new YamlConfiguration();
        file.set("config-version", 3);
        for (String name : List.of("world", world, world.substring(0, world.indexOf('.')))) {
            for (ProtectionKey rule : ProtectionKey.CONFIG_ORDER) {
                String path = "worlds." + name + "." + rule.configKey();
                if (!file.isSet(path)) {
                    file.set(path, ConfigSchema.defaultValue(name, rule));
                    file.setInlineComments(path, name.equals(world) ? List.of() : List.of(rule.description()));
                }
            }
        }
        file.set("worlds." + world + ".creeper", false);
        return file.saveToString();
    }
}
