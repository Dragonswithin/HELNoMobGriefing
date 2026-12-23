package io.github.dragonswithin.nomobgriefing.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dragonswithin.nomobgriefing.GriefingConfigFixture;
import io.github.dragonswithin.nomobgriefing.ProtectionKey;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Proves what the reads of {@link GriefingTools} answer and refuse, that they agree with the plugin's own
 * {@code /nmg}, and that asking changes nothing. The settings are those of {@link GriefingConfigFixture}, as a
 * server has them after its start. Every answer passes through its JSON form, so a test sees what a caller
 * sees. The change {@code set_rule} is proved in {@link SetRuleTest} and the socket in {@link ToolSocketTest}.
 */
class GriefingToolsTest {
    /** Two of these worlds are loaded, and the End too. The start adds the End and the rules that are missing here. */
    private static final String FILE = """
            config-version: 3
            worlds:
              world:
                creeper: false
                tnt: false
                sheep: true
                wither: sometimes
              world_nether:
                ghast: false
              Museum:
                item_pickup: false
            """;

    @TempDir
    private Path folder;
    private GriefingConfigFixture server;
    private ToolCatalog catalog;

    @BeforeEach
    void start() {
        server = GriefingConfigFixture.startedIn(folder, FILE, "world", "world_nether", "world_the_end");
        catalog = GriefingTools.catalog(server.config(), "1.2.3-test", Logger.getAnonymousLogger());
    }

    @Test
    void statusCountsTheRulesAndTheWorlds() throws Exception {
        Map<?, ?> status = ask("status", Map.of());

        assertEquals("1.2.3-test", status.get("version"));
        assertEquals(3L, status.get("configurationVersion"));
        assertEquals(22L, status.get("rules"));
        assertEquals(3L, status.get("worldsLoaded"));
        assertEquals(1L, status.get("worldsConfiguredButNotLoaded"));
        assertEquals(4L, status.get("total"));
        assertEquals(List.of(
                Map.of("world", "world", "loaded", true, "configured", true, "blockedRules", 6L),
                Map.of("world", "world_nether", "loaded", true, "configured", true, "blockedRules", 1L),
                Map.of("world", "world_the_end", "loaded", true, "configured", true, "blockedRules", 0L),
                Map.of("world", "Museum", "loaded", false, "configured", true, "blockedRules", 1L)
        ), status.get("worlds"));
    }

    @Test
    void rulesAgreeWithTheListCommandInEveryWorld() throws Exception {
        List<?> worlds = worlds(ask("rules", Map.of()));

        assertEquals(List.of("world", "world_nether", "world_the_end", "Museum"), names(worlds));
        for (Object entry : worlds) {
            assertEquals(listed((String) ((Map<?, ?>) entry).get("world")), ((Map<?, ?>) entry).get("rules"));
        }
    }

    /** Such as version 3.1.0 left it: that one took the dot for a path and invented the world {@code my}. */
    @Test
    void aWorldWithADotInItsNameIsOneWorld() throws Exception {
        server = GriefingConfigFixture.startedIn(folder,
                "config-version: 3\nworlds:\n  my:\n    world:\n      creeper: false\n    creeper: true\n", "my.world");
        catalog = GriefingTools.catalog(server.config(), "1.2.3-test", Logger.getAnonymousLogger());

        assertEquals(List.of(Map.of("world", "my.world", "loaded", true, "configured", true, "blockedRules", 1L)),
                worlds(ask("status", Map.of())));
        assertEquals(listed("my.world"), ((Map<?, ?>) worlds(ask("rules", Map.of())).getFirst()).get("rules"));
        Map<?, ?> answer = ask("explain", Map.of("rule", "creeper", "world", "my.world"));
        assertEquals("blocked", answer.get("state"));
        assertEquals("configured", answer.get("source"));
        assertEquals("The setting worlds.my.world.creeper is false, so this plugin blocks what the rule covers.",
                answer.get("reason"));
    }

    @Test
    void rulesFilterByWorldAndByRule() throws Exception {
        assertEquals(List.of(Map.of("world", "world_nether", "loaded", true, "configured", true,
                "rules", Map.of("ghast", "blocked"))), worlds(ask("rules", Map.of("world", "WORLD_NETHER", "rule", "ghast"))));

        List<?> everywhere = worlds(ask("rules", Map.of("rule", "creeper")));
        assertEquals(4, everywhere.size());
        assertEquals(List.of("blocked", "allowed", "allowed", "allowed"), everywhere.stream()
                .map(entry -> ((Map<?, ?>) ((Map<?, ?>) entry).get("rules")).get("creeper"))
                .toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "rules"})
    void pagesTheWorlds(String operation) throws Exception {
        Map<?, ?> first = ask(operation, Map.of("limit", 3L));
        assertEquals(List.of("world", "world_nether", "world_the_end"), names(worlds(first)));
        assertEquals(4L, first.get("total"));
        assertEquals(3L, first.get("nextOffset"));

        Map<?, ?> last = ask(operation, Map.of("limit", 3L, "offset", first.get("nextOffset")));
        assertEquals(List.of("Museum"), names(worlds(last)));
        assertFalse(last.containsKey("nextOffset"));

        Map<?, ?> beyond = ask(operation, Map.of("offset", 50L));
        assertEquals(List.of(), beyond.get("worlds"));
        assertEquals(4L, beyond.get("total"));
        assertFalse(beyond.containsKey("nextOffset"));
    }

    @Test
    void explainsARuleThatBlocks() throws Exception {
        Map<?, ?> answer = ask("explain", Map.of("rule", "creeper", "world", "World"));

        assertEquals("creeper", answer.get("rule"));
        assertEquals("world", answer.get("world"));
        assertEquals(true, answer.get("loaded"));
        assertEquals("blocked", answer.get("state"));
        assertEquals("configured", answer.get("source"));
        assertEquals("The setting worlds.world.creeper is false, so this plugin blocks what the rule covers.",
                answer.get("reason"));
        assertEquals("Creepers", answer.get("causedBy"));
        assertEquals(List.of("EntityExplodeEvent", "EntityDamageByEntityEvent", "HangingBreakByEntityEvent"),
                ((List<?>) answer.get("covers")).stream().map(change -> ((Map<?, ?>) change).get("event")).toList());
        assertTrue(answer.get("doesNotCover").toString().contains("players, mobs and animals still take its damage"));
        assertEquals("/nmg creeper enable world", answer.get("toChange"));
    }

    @Test
    void explainsWhereAnAllowedRuleComesFrom() throws Exception {
        assertAllowed("sheep", "world", "configured", "The setting worlds.world.sheep is true");
        assertAllowed("wither", "world", "default", "The setting worlds.world.wither is missing, or neither true nor false");
        assertAllowed("creeper", "world_the_end", "configured", "The setting worlds.world_the_end.creeper is true");
        assertEquals("blocked", ask("explain", Map.of("rule", "enderman", "world", "world")).get("state"));
        assertEquals(false, ask("explain", Map.of("rule", "sheep", "world", "Museum")).get("loaded"));

        server.createWorld("Fresh");
        assertAllowed("creeper", "Fresh", "default", "This world has no settings, and without them every rule is allowed");
    }

    @ParameterizedTest
    @EnumSource
    void explainsEveryRuleInTheWordsBesideIt(ProtectionKey rule) throws Exception {
        Map<?, ?> answer = ask("explain", Map.of("rule", rule.configKey(), "world", "world"));

        assertEquals(rule.coverage().causedBy(), answer.get("causedBy"));
        assertEquals(rule.coverage().notCovered(), answer.get("doesNotCover"));
        assertEquals(rule.coverage().changes().stream()
                .map(change -> Map.of("change", change.description(), "event", change.event().getSimpleName()))
                .toList(), answer.get("covers"));
    }

    @Test
    void theCommandThatExplainNamesReallyChangesTheRuleAndUndoesIt() throws Exception {
        Map<String, Object> question = Map.of("rule", "item_pickup", "world", "Museum");
        for (String expected : List.of("allowed", "blocked")) {
            String command = (String) ask("explain", question).get("toChange");
            server.nmg(command.substring("/nmg ".length()).split(" "));
            assertEquals(expected, ask("explain", question).get("state"));
            assertEquals(listed("Museum"), ((Map<?, ?>) worlds(ask("rules", Map.of("world", "Museum"))).getFirst()).get("rules"));
        }
    }

    @Test
    void refusesWhatItDoesNotKnowAndNamesWhatItDoes() {
        for (String operation : List.of("rules", "explain")) {
            ToolFailure unknown = refused(operation, Map.of("rule", "creeper", "world", "wrold"));
            assertEquals(ToolFailure.Code.NOT_FOUND, unknown.code());
            assertTrue(unknown.getMessage().startsWith("Unknown world: wrold."));
            assertTrue(unknown.getMessage().endsWith("world, world_nether, world_the_end, Museum"));

            assertInvalid(operation, Map.of("rule", "zombie", "world", "world"), "rule must be one of blaze, creeper, door");
            assertInvalid(operation, Map.of("rule", "creeper", "world", " "), "world must be a text");
            assertInvalid(operation, Map.of("rule", "creeper", "world", "world", "mob", "creeper"), "Unknown input");
        }
        assertInvalid("explain", Map.of("world", "world"), "rule is required");
        assertInvalid("explain", Map.of("rule", "creeper"), "world is required");
        assertInvalid("rules", Map.of("limit", 101L), "limit must be a whole number from 1 to 100");
        assertInvalid("status", Map.of("offset", -1L), "offset must be a whole number from 0");
        assertEquals(ToolFailure.Code.UNKNOWN_TOOL, refused("enable", Map.of()).code());
    }

    @Test
    void askingLeavesNoTrace() throws Exception {
        String disk = server.disk();
        List<String> inForce = server.inForce();

        for (String world : List.of("world", "world_nether", "world_the_end", "Museum")) {
            ask("rules", Map.of("world", world));
            ask("explain", Map.of("rule", "creeper", "world", world));
        }
        ask("status", Map.of());
        refused("explain", Map.of("rule", "creeper", "world", "elsewhere"));

        assertEquals(disk, server.disk());
        assertEquals(inForce, server.inForce());
        assertEquals(List.of("world", "world_nether", "world_the_end", "Museum"), server.config().getKnownWorldNames());
    }

    @Test
    void readsOnTheServerThreadAndNamesTheCommandThatChanges() throws Exception {
        for (String operation : List.of("status", "rules")) {
            assertEquals(ToolCatalog.Lane.SERVER, catalog.prepare(operation, Map.of(), ToolAccess.READ).lane());
        }
        assertEquals(ToolCatalog.Lane.SERVER,
                catalog.prepare("explain", Map.of("rule", "tnt", "world", "world"), ToolAccess.READ).lane());

        Map<?, ?> described = json(catalog.describe(ToolAccess.READ));
        assertEquals("HEL-NoMobGriefing", described.get("plugin"));
        assertEquals(List.of("status", "rules", "explain"), ((List<?>) described.get("operations")).stream()
                .map(operation -> ((Map<?, ?>) operation).get("name"))
                .toList());
        Map<?, ?> command = (Map<?, ?>) ((List<?>) described.get("commands")).getFirst();
        assertEquals("/nmg <mob> <enable|disable> [world]", command.get("usage"));
        assertTrue(((String) command.get("effect")).contains("undoes it"));
    }

    private void assertAllowed(String rule, String world, String source, String reason) throws Exception {
        Map<?, ?> answer = ask("explain", Map.of("rule", rule, "world", world));
        assertEquals("allowed", answer.get("state"));
        assertEquals(source, answer.get("source"));
        assertTrue(((String) answer.get("reason")).startsWith(reason), () -> "" + answer.get("reason"));
        assertTrue(((String) answer.get("reason")).contains("A game rule such as mob_griefing or another plugin still can."));
        assertEquals("/nmg " + rule + " disable " + world, answer.get("toChange"));
    }

    private void assertInvalid(String operation, Map<String, Object> input, String message) {
        ToolFailure refusal = refused(operation, input);
        assertEquals(ToolFailure.Code.INVALID_INPUT, refusal.code());
        assertTrue(refusal.getMessage().contains(message), refusal::getMessage);
    }

    private ToolFailure refused(String operation, Map<String, Object> input) {
        return assertThrows(ToolFailure.class, () -> ask(operation, input));
    }

    private Map<?, ?> ask(String operation, Map<String, Object> input) throws Exception {
        return json(catalog.prepare(operation, input, ToolAccess.READ).read());
    }

    private static Map<?, ?> json(Map<String, Object> answer) {
        return (Map<?, ?>) ToolJson.read(ToolJson.write(answer));
    }

    private static List<?> worlds(Map<?, ?> answer) {
        return (List<?>) answer.get("worlds");
    }

    private static List<?> names(List<?> worlds) {
        return worlds.stream().map(entry -> ((Map<?, ?>) entry).get("world")).toList();
    }

    /** What {@code /nmg list} shows for a world, in the words of the tools. The first line is a heading. */
    private Map<String, String> listed(String world) {
        return server.nmg("list", world).stream()
                .skip(1)
                .map(line -> line.split(": "))
                .collect(Collectors.toMap(line -> line[0],
                        line -> Map.of("enabled", "allowed", "disabled", "blocked").get(line[1])));
    }
}
