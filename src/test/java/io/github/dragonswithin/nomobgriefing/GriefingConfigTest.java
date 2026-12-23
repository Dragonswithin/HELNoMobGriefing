package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Proves how {@link GriefingConfig} holds and changes the rules of each world: what counts at once and what from the next
 * start, that the owner's edits in {@code config.yml} and the plugin's changes leave each other alone, and which worlds it
 * knows. A damaged file at a start is proved in {@link ConfigFileTest}, and what a start adds in {@link ConfigSchemaTest}.
 */
class GriefingConfigTest {
    private static final String FILE = """
            config-version: 3
            worlds:
              world:
                creeper: false
              Museum:
                item_pickup: false
            ai-tools:
              access: read
            note: mine
            """;
    private static final String TAB = "config-version: 3\nworlds:\n\tworld:\n    creeper: false\n";
    private static final String FAULT_OF_TAB = "config.yml cannot be read: line 3: found character '\\t(TAB)' that cannot "
            + "start any token. (Do not use \\t(TAB) for indentation)";
    /** What a world that loads for the first time adds to the file. */
    private static final String SECTION_OF_FRESH = "  # Settings for world 'Fresh'\\.\n  Fresh:\n(    [a-z_]+: true # .*\n){22}";

    @TempDir
    private Path folder;
    private GriefingConfigFixture server;

    @BeforeEach
    void start() {
        server = GriefingConfigFixture.startedIn(folder, FILE, "world", "world_nether");
    }

    @Test
    void anEditWhileTheServerRunsCountsFromTheNextStart() {
        List<String> inForce = server.inForce();
        editEverywhere();
        String edited = server.disk();
        assertEquals(inForce, server.inForce());
        assertEquals("read", server.config().getAiToolsAccess());

        server.restart();

        assertTrue(server.disk().contains("Ask before you open the Museum."));
        assertEditsAreInForce();
        assertNotEquals(edited, server.disk(), "The start adds the other rules of the Garden.");
    }

    @Test
    void anEditAndACommandBothCount() {
        editEverywhere();
        String edited = server.disk();

        assertEquals(List.of("tnt is now disabled in world."), server.nmg("tnt", "disable", "world"));

        assertFalse(server.config().isAllowed("world", ProtectionKey.TNT));
        assertTrue(server.config().isAllowed("world", ProtectionKey.BLAZE));
        assertEquals("read", server.config().getAiToolsAccess());
        assertEquals(edited.replaceFirst("(  world:\n(    .*\n)*?)    tnt: true ", "$1    tnt: false "), server.disk());
        assertNotEquals(edited, server.disk());
        server.restart();
        assertEditsAreInForce();
        assertFalse(server.config().isAllowed("world", ProtectionKey.TNT));
    }

    @Test
    void anEditAndANewWorldBothCount() {
        editEverywhere();
        String edited = server.disk();

        server.loadWorld("Fresh");

        assertTrue(server.config().isConfigured("Fresh", ProtectionKey.TNT));
        assertTrue(server.config().isAllowed("world", ProtectionKey.BLAZE));
        assertEquals(edited, server.disk().replaceFirst(SECTION_OF_FRESH, ""));
        assertNotEquals(edited, server.disk());
        server.restart();
        assertEditsAreInForce();
        assertTrue(server.config().isConfigured("Fresh", ProtectionKey.TNT));
    }

    /** The owner prepares a world before it is there. Its rules in the file stay, and the plugin adds the others. */
    @Test
    void rulesThatWaitForANewWorldStay() {
        server.edit("  # Settings for world 'Museum'.\n", "  Fresh:\n    tnt: false\n  # Settings for world 'Museum'.\n");

        server.loadWorld("Fresh");

        assertTrue(server.config().isAllowed("Fresh", ProtectionKey.TNT));
        assertTrue(server.disk().contains("  Fresh:\n    tnt: false # "), server::disk);
        server.restart();
        assertFalse(server.config().isAllowed("Fresh", ProtectionKey.TNT));
        assertTrue(server.config().isAllowed("Fresh", ProtectionKey.SHEEP));
    }

    @ParameterizedTest
    @CsvSource({"creeper: true, disable", "creeper: true, enable", "creeper: sometimes, disable"})
    void ofAnEditAndACommandForTheSameRuleTheLaterCounts(String edit, String action) {
        server.edit("  world:\n    creeper: false", "  world:\n    " + edit);

        server.nmg("creeper", action, "world");

        server.restart();
        assertEquals(action.equals("enable"), server.config().isAllowed("world", ProtectionKey.CREEPER));
    }

    /** Nothing is to be written then, so the plugin does not even set the file in order. */
    @Test
    void aFileThatSaysSoAlreadyIsLeftAsItIs() {
        server.edit("  world:\n    creeper: false", "  world:\n\n\n    creeper:   true");
        String edited = server.disk();

        server.nmg("creeper", "enable", "world");
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(edited, server.disk());

        server.restart();
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(edited, server.disk());
    }

    @ParameterizedTest
    @ValueSource(strings = {TAB, "worlds: [", "just words", "note: !unknown words\n"})
    void aFileDamagedWhileTheServerRunsIsNotTouched(String damaged) {
        server.write(damaged);

        List<String> answer = server.nmg("creeper", "enable", "world");
        server.loadWorld("Fresh");

        assertEquals("creeper is now enabled in world.", answer.getFirst());
        assertTrue(answer.getLast().startsWith("This counts until the server stops and is not saved, because config.yml cannot "
                + "be read: "), answer::toString);
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isConfigured("Fresh", ProtectionKey.CREEPER));
        assertEquals(damaged, server.disk());
        server.restart();
        assertEquals(damaged, GriefingConfigFixture.read(folder.resolve("config-damaged-1.yml")));
    }

    @Test
    void whatIsNotSavedIsSaidWithTheReasonAndCanBeSavedLater() {
        String valid = server.disk();
        server.write(TAB);

        assertEquals(List.of("creeper is now enabled in world.", "This counts until the server stops and is not saved, because "
                + FAULT_OF_TAB + ". Give the command again once that is repaired."), server.nmg("creeper", "enable", "world"));
        server.loadWorld("Fresh");
        assertEquals(List.of("WARNING The default rules of the world Fresh are in force until the server stops and are not "
                + "saved, because " + FAULT_OF_TAB + ". The next start adds them, once that is repaired."), server.log());

        server.write(valid);
        assertEquals(1, server.nmg("creeper", "enable", "world").size());
        server.restart();
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isConfigured("Fresh", ProtectionKey.CREEPER));
    }

    @Test
    void missingSettingsTakeEffectAtTheStartAndWhenAWorldLoads() {
        server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "world");

        assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("world", ProtectionKey.TNT));

        server.loadWorld("Garden");

        assertTrue(server.config().isConfigured("Garden", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("Garden", ProtectionKey.CREEPER));
        assertTrue(server.disk().contains("\n  Garden:\n"));
    }

    @Test
    void knownWorldsAreTheLoadedOnesAndThoseWithSettings() {
        assertEquals(List.of("world", "world_nether", "Museum"), server.config().getKnownWorldNames());
        server.createWorld("Fresh");
        assertEquals(List.of("world", "world_nether", "Fresh", "Museum"), server.config().getKnownWorldNames());
    }

    /** The world is there before the plugin starts, is not there, and loads after that. */
    @ParameterizedTest
    @ValueSource(strings = {"my.world", "a.b.c", "1.20", "world.tnt", "my..world", ".my."})
    void aWorldWithDotsInItsNameKeepsItsRules(String world) {
        server.loadWorld(world);
        server.nmg("creeper", "disable", world);
        List<String> inForce = server.inForce();
        String disk = server.disk();

        server.restart();
        assertEquals(inForce, server.inForce());
        assertEquals(List.of("creeper: disabled"), blocked(world));

        server.unloadWorld(world);
        server.restart();
        assertEquals(List.of("world", "world_nether", "Museum", world), server.config().getKnownWorldNames());
        assertEquals(List.of("creeper: disabled"), blocked(world));

        server.loadWorld(world);
        assertEquals(List.of("creeper: disabled"), blocked(world));
        assertEquals(disk, server.disk());
    }

    /** The last one is named like a rule of the first. */
    @Test
    void worldsWhoseNamesBeginAlikeKeepTheirOwnRules() {
        for (String world : List.of("my", "my.world", "my.tnt")) {
            server.loadWorld(world);
        }
        server.nmg("creeper", "disable", "my.tnt");
        server.nmg("sheep", "disable", "my.world");
        server.nmg("tnt", "disable", "my");

        server.restart();

        assertEquals(List.of("tnt: disabled"), blocked("my"));
        assertEquals(List.of("sheep: disabled"), blocked("my.world"));
        assertEquals(List.of("creeper: disabled"), blocked("my.tnt"));
    }

    /** The rules that {@code /nmg list} shows as disabled in a world. */
    private List<String> blocked(String world) {
        return server.nmg("list", world).stream().filter(line -> line.endsWith(": disabled")).toList();
    }

    /** A rule in two worlds, a world that is not there yet, the access, an own line, a comment more and one less. */
    private void editEverywhere() {
        server.edit("  world:\n    creeper: false # Creeper explosion block damage and protected entity damage.\n    blaze: true",
                "  world:\n    creeper: false # Creeper explosion block damage and protected entity damage.\n    blaze: false");
        server.edit("  Museum:\n    item_pickup: false", "  Museum:\n    item_pickup: true");
        server.edit("  # Settings for world 'Museum'.\n", "  Garden:\n    tnt: false\n  # Settings for world 'Museum'.\n");
        server.edit("access: read", "access: full");
        server.edit("note: mine", "note: yours");
        server.edit("# Per-world mob griefing settings.\n",
                "# Per-world mob griefing settings.\n# Ask before you open the Museum.\n");
        server.edit("# Config schema version. HEL-NoMobGriefing sets this, so leave it as it is.\n", "");
    }

    private void assertEditsAreInForce() {
        assertFalse(server.config().isAllowed("world", ProtectionKey.BLAZE));
        assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("Museum", ProtectionKey.ITEM_PICKUP));
        assertFalse(server.config().isAllowed("Garden", ProtectionKey.TNT));
        assertEquals("full", server.config().getAiToolsAccess());
        assertTrue(server.disk().contains("\nnote: yours\n"));
        assertEquals(List.of(), server.log());
    }
}
