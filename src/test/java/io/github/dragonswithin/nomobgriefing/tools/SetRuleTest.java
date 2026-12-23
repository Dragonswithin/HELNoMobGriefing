package io.github.dragonswithin.nomobgriefing.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dragonswithin.nomobgriefing.GriefingConfigFixture;
import io.github.dragonswithin.nomobgriefing.ProtectionKey;
import io.github.dragonswithin.nomobgriefing.RuleCoverage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Proves {@code set_rule} of {@link GriefingTools}: what its plan says, what applying it leaves in the settings, in the
 * file and in the log, what it refuses, that {@code /nmg} does the same, and that it leaves alone what the owner edits in
 * the file meanwhile. The settings are those of {@link GriefingConfigFixture}. {@link ToolPlans} plans and applies here as
 * it does behind the socket. What holds for every plugin's changes is proved in {@link ToolSocketTest}.
 */
class SetRuleTest {
    /** The start adds the Nether and every rule that is missing here. The rule {@code wither} counts as allowed. */
    private static final String FILE = """
            config-version: 3
            worlds:
              world:
                creeper: false
                wither: sometimes
              Museum:
                item_pickup: false
            ai-tools:
              access: full
            """;

    @TempDir
    private Path folder;
    private final List<String> log = new ArrayList<>();
    private final Logger logger = new Logger(null, null) {
        @Override
        public void log(LogRecord entry) {
            log.add(entry.getLevel() + " " + entry.getMessage());
        }
    };
    private final ToolPlans plans = new ToolPlans(Duration.ofMinutes(10), logger);
    private GriefingConfigFixture server;
    private ToolCatalog catalog;

    @BeforeEach
    void start() {
        server = GriefingConfigFixture.startedIn(folder, FILE, "world", "world_nether");
        catalog = GriefingTools.catalog(server.config(), "1.2.3-test", logger);
    }

    @Test
    void aPlanSaysWhatWillBeDifferentAndChangesNothing() throws Exception {
        String disk = server.disk();
        List<String> inForce = server.inForce();

        Map<?, ?> plan = plan("creeper", "WORLD", true);

        assertEquals("From now on the rule creeper is allowed in world, also after a restart, because it is saved in config.yml. "
                + "Griefing caused by: Creepers. The plugin does not stop: Blocks that a creeper's explosion breaks; Damage to "
                + "armor stands and to things that are not alive, such as dropped items, end crystals and the items in item "
                + "frames; Paintings, item frames and leash knots that it knocks down.", plan.get("effect"));
        assertEquals(setting("creeper", "world", "blocked", "configured", "blocked"), plan.get("before"));
        assertEquals("Call set_rule again with the same rule and world and allowed false.", plan.get("undo"));
        assertEquals(false, plan.get("permanent"));
        assertEquals(disk, server.disk());
        assertEquals(inForce, server.inForce());
        assertEquals(List.of(), log);
    }

    @ParameterizedTest
    @EnumSource
    void theEffectSaysWhatEachRuleCovers(ProtectionKey rule) throws Exception {
        boolean allowed = !server.config().isAllowed("world", rule);

        String effect = (String) plan(rule.configKey(), "world", allowed).get("effect");

        assertTrue(effect.startsWith("From now on the rule " + rule.configKey() + (allowed ? " is allowed" : " is blocked")
                + " in world, also after a restart"), effect);
        assertTrue(effect.contains("Griefing caused by: " + rule.coverage().causedBy() + ". The plugin "
                + (allowed ? "does not stop: " : "stops: ")), effect);
        for (RuleCoverage.Change change : rule.coverage().changes()) {
            assertTrue(effect.contains(change.description()), effect);
        }
    }

    @Test
    void theEffectSaysWhenTheWorldIsNotLoaded() throws Exception {
        assertTrue(((String) plan("item_pickup", "museum", true).get("effect")).contains(" This world is not loaded now. "));
        assertFalse(((String) plan("sheep", "world", false).get("effect")).contains("not loaded"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"world_nether", "my.world"})
    void aChangeCountsAtOnceAndIsSavedAndLogged(String world) throws Exception {
        server.loadWorld("my.world");

        Map<?, ?> made = change("sheep", world, false);

        assertEquals(setting("sheep", world, "allowed", "configured", "allowed"), made.get("before"));
        assertEquals(setting("sheep", world, "blocked", "configured", "blocked"), made.get("after"));
        assertEquals(1, log.size());
        assertTrue(log.getFirst().startsWith("INFO An AI assistant changed something: set_rule {\"rule\":\"sheep\","
                + "\"world\":\"" + world + "\",\"allowed\":false}. Before: "), log.getFirst());
        List<String> inForce = server.inForce();
        server.restart();
        assertEquals(inForce, server.inForce());
        assertFalse(server.config().isAllowed(world, ProtectionKey.SHEEP));
        assertTrue(server.config().isAllowed("world", ProtectionKey.SHEEP));
    }

    @ParameterizedTest
    @EnumSource
    void theCommandDoesTheSame(ProtectionKey rule) throws Exception {
        GriefingConfigFixture other =
                GriefingConfigFixture.startedIn(folder.resolve("other"), FILE, "world", "world_nether");
        boolean before = server.config().isAllowed("world", rule);
        for (boolean allowed : new boolean[] {!before, before}) {
            change(rule.configKey(), "World", allowed);
            other.nmg(rule.configKey(), allowed ? "enable" : "disable", "World");

            assertEquals(allowed, server.config().isAllowed("world", rule));
            assertEquals(other.nmg("list", "world"), server.nmg("list", "world"));
            assertEquals(other.disk(), server.disk());
        }
    }

    @Test
    void theUndoBringsBackTheSameFile() throws Exception {
        String before = server.disk();

        change("creeper", "world", true);
        assertNotEquals(before, server.disk());
        change("creeper", "world", false);

        assertEquals(before, server.disk());
    }

    @Test
    void refusesWhatIsSoAlready() {
        String disk = server.disk();

        refused(ToolFailure.Code.REFUSED, "The rule creeper is already blocked in world", "creeper", "World", false);
        refused(ToolFailure.Code.REFUSED, "The rule sheep is already allowed in world_nether", "sheep", "world_nether", true);

        assertEquals(disk, server.disk());
    }

    @Test
    void writesDownWhatTheFileDoesNotSay() throws Exception {
        Map<?, ?> plan = plan("wither", "world", true);
        assertTrue(((String) plan.get("effect")).startsWith("The rule wither stays allowed in world. config.yml says neither "
                + "true nor false for it and gets true, which is saved."), () -> "" + plan.get("effect"));
        assertEquals("There is nothing to undo now: the rule is allowed before and after.", plan.get("undo"));

        Map<?, ?> made = apply(plan, "wither", "world", true);

        assertEquals(setting("wither", "world", "allowed", "default", "nothing"), made.get("before"));
        assertEquals(setting("wither", "world", "allowed", "configured", "allowed"), made.get("after"));
        assertTrue(server.disk().contains("    wither: true "));
        refused(ToolFailure.Code.REFUSED, "already allowed in world", "wither", "world", true);
    }

    @Test
    void aWorldWithoutSettingsGetsThemAll() throws Exception {
        server.createWorld("Fresh");

        Map<?, ?> made = change("creeper", "Fresh", false);

        assertEquals(setting("creeper", "Fresh", "allowed", "default", "nothing"), made.get("before"));
        assertEquals(setting("creeper", "Fresh", "blocked", "configured", "blocked"), made.get("after"));
        server.restart();
        assertTrue(server.config().isConfigured("Fresh", ProtectionKey.TNT));
        assertFalse(server.config().isAllowed("Fresh", ProtectionKey.CREEPER));
    }

    @ParameterizedTest
    @CsvSource({"zombie, world", "creeper, wrold", ", world", "creeper, "})
    void refusesUnknownRulesAndWorldsAsExplainDoes(String rule, String world) {
        Map<String, Object> input = ToolJson.object("rule", rule, "world", world);
        ToolFailure asked = assertThrows(ToolFailure.class, () -> catalog.prepare("explain", input, ToolAccess.READ).read());

        ToolFailure refusal = refused(asked.code(), asked.getMessage(), rule, world, false);

        assertEquals(asked.getMessage(), refusal.getMessage());
    }

    @Test
    void takesNoChangeWithoutTheWishedState() {
        refused(ToolFailure.Code.INVALID_INPUT, "allowed is required", "creeper", "world", null);
        refused(ToolFailure.Code.INVALID_INPUT, "allowed must be true or false", "creeper", "world", "yes");
    }

    /** Another rule, a world that is not there yet, the access of this very tool, and a comment. */
    @Test
    void anEditOfTheFileAndAChangeBothCount() throws Exception {
        server.edit("  Museum:\n    item_pickup: false", "  Museum:\n    item_pickup: true");
        server.edit("  # Settings for world 'Museum'.\n", "  Garden:\n    tnt: false\n  # Settings for world 'Museum'.\n");
        server.edit("access: full", "access: read");
        server.edit("# Per-world mob griefing settings.\n", "# Per-world mob griefing settings.\n# Ask first.\n");
        String edited = server.disk();

        change("creeper", "world", true);

        assertEquals(edited.replace("  world:\n    creeper: false", "  world:\n    creeper: true"), server.disk());
        assertFalse(server.config().isAllowed("Museum", ProtectionKey.ITEM_PICKUP));
        server.restart();
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("Museum", ProtectionKey.ITEM_PICKUP));
        assertFalse(server.config().isAllowed("Garden", ProtectionKey.TNT));
        assertTrue(server.disk().contains("  access: read\n") && server.disk().contains("# Ask first.\n"));
    }

    /** The file says true already, and somebody wants that now. The plan shows both, and the undo gives back both. */
    @Test
    void anEditOfTheSameRuleCanCountAtOnce() throws Exception {
        server.edit("  world:\n    creeper: false", "  world:\n    creeper: true");
        String edited = server.disk();

        Map<?, ?> plan = plan("creeper", "world", true);
        Map<?, ?> made = apply(plan, "creeper", "world", true);

        assertEquals(setting("creeper", "world", "blocked", "configured", "allowed"), made.get("before"));
        assertEquals(setting("creeper", "world", "allowed", "configured", "allowed"), made.get("after"));
        assertEquals("Call set_rule again with the same rule and world and allowed false. For the next start, set "
                + "worlds.world.creeper in config.yml back to true.", plan.get("undo"));
        assertEquals(edited, server.disk());
    }

    @Test
    void anEditOfTheSameRuleGivesWayToAChangeThatNamesIt() throws Exception {
        server.edit("  world:\n    creeper: false", "  world:\n    creeper: true");

        Map<?, ?> plan = plan("creeper", "world", false);
        Map<?, ?> made = apply(plan, "creeper", "world", false);

        assertTrue(((String) plan.get("effect")).startsWith("The rule creeper stays blocked in world. config.yml says true for "
                + "it, which would count from the next start, and gets false, which is saved. "), () -> "" + plan.get("effect"));
        assertEquals("There is nothing to undo now: the rule is blocked before and after. For the next start, set "
                + "worlds.world.creeper in config.yml back to true.", plan.get("undo"));
        assertEquals(setting("creeper", "world", "blocked", "configured", "allowed"), made.get("before"));
        assertEquals(setting("creeper", "world", "blocked", "configured", "blocked"), made.get("after"));
        server.restart();
        assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));
    }

    @Test
    void anEditElsewhereDoesNotHideThatThereIsNothingToChange() {
        server.edit("access: full", "access: off");

        refused(ToolFailure.Code.REFUSED, "There is nothing to change", "creeper", "world", false);
    }

    /** The first file is damaged, and the second holds a name twice. */
    @ParameterizedTest
    @ValueSource(strings = {"worlds: [", FILE + "note: one\nnote: two\n"})
    void whileTheFileCannotBeWrittenAChangeCountsForThisRunOnly(String refused) throws Exception {
        server.write(refused);
        String fault = "because " + assertThrows(IOException.class,
                () -> server.config().readSaved("world", ProtectionKey.CREEPER)).getMessage() + ".";

        Map<?, ?> plan = plan("creeper", "world", true);
        Map<?, ?> made = apply(plan, "creeper", "world", true);

        assertTrue(((String) plan.get("effect")).startsWith("From now on the rule creeper is allowed in world, but only until "
                + "the server stops. It is not saved, " + fault + " Griefing caused by: "), () -> "" + plan.get("effect"));
        assertEquals("Call set_rule again with the same rule and world and allowed false.", plan.get("undo"));
        assertEquals(setting("creeper", "world", "blocked", "configured", "unreadable"), made.get("before"));
        assertEquals(setting("creeper", "world", "allowed", "configured", "unreadable"), made.get("after"));
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(refused, server.disk());
        assertEquals(1, log.size());
        refused(ToolFailure.Code.REFUSED, "The rule creeper is already allowed in world. That cannot be saved now, " + fault
                + " Repair that first.", "creeper", "world", true);
    }

    @Test
    void aFileThatIsGoneIsWrittenAgainWithAllSettings() throws Exception {
        Files.delete(folder.resolve("config.yml"));

        Map<?, ?> made = change("creeper", "world", true);

        assertEquals("nothing", ((Map<?, ?>) made.get("before")).get("saved"));
        assertEquals("allowed", ((Map<?, ?>) made.get("after")).get("saved"));
        List<String> inForce = server.inForce();
        server.restart();
        assertEquals(inForce, server.inForce());
    }

    @Test
    void anEditBetweenPlanAndApplyStaysAndRefusesOnlyAPlanForTheSameRule() throws Exception {
        Map<?, ?> planned = plan("creeper", "world", true);
        server.edit("  Museum:\n    item_pickup: false", "  Museum:\n    item_pickup: true");
        apply(planned, "creeper", "world", true);
        assertTrue(server.disk().contains("  Museum:\n    item_pickup: true"));

        Map<?, ?> outdated = plan("sheep", "world_nether", false);
        server.edit("  world_nether:\n    blaze: true", "  world_nether:\n    sheep: maybe\n    blaze: true");
        String edited = server.disk().replaceFirst("(?s)(sheep: maybe.*?)    sheep: true [^\n]*\n", "$1");
        server.write(edited);
        ToolFailure refusal = assertThrows(ToolFailure.class, () -> apply(outdated, "sheep", "world_nether", false));

        assertEquals(ToolFailure.Code.CHANGED, refusal.code());
        assertEquals(edited, server.disk());
        assertTrue(server.config().isAllowed("world_nether", ProtectionKey.SHEEP));
        assertEquals(1, log.size());
    }

    @Test
    void aStateThatMovedOnRefusesThePlan() throws Exception {
        Map<?, ?> written = plan("wither", "world", false);
        server.nmg("wither", "enable", "world");
        assertEquals(ToolFailure.Code.CHANGED,
                assertThrows(ToolFailure.class, () -> apply(written, "wither", "world", false)).code());

        Map<?, ?> unloaded = plan("sheep", "world_nether", false);
        server.unloadWorld("world_nether");
        assertEquals(ToolFailure.Code.CHANGED,
                assertThrows(ToolFailure.class, () -> apply(unloaded, "sheep", "world_nether", false)).code());

        Map<?, ?> done = plan("tnt", "world", false);
        server.nmg("tnt", "disable", "world");
        assertEquals(ToolFailure.Code.REFUSED,
                assertThrows(ToolFailure.class, () -> apply(done, "tnt", "world", false)).code());

        assertTrue(server.config().isAllowed("world", ProtectionKey.WITHER));
        assertTrue(server.config().isAllowed("world_nether", ProtectionKey.SHEEP));
        assertEquals(List.of(), log);
    }

    /** A folder with something in it stands where the new text would be written first, so the disk refuses the save. */
    @Test
    void saysThatAChangeIsInForceAndNotSaved() throws Exception {
        String disk = server.disk();
        Path inTheWay = Files.createDirectories(folder.resolve("config.yml.tmp/in the way"));

        ToolFailure failure = assertThrows(ToolFailure.class, () -> change("creeper", "world", true));

        assertEquals(ToolFailure.Code.FAILED, failure.code());
        assertEquals("The rule creeper is now allowed in world, but only until the server stops. It is not saved, because "
                + "config.yml cannot be written: DirectoryNotEmptyException. Call set_rule again once that is repaired.",
                failure.getMessage());
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(disk, server.disk());
        assertEquals(List.of("WARNING An AI assistant changed something that config.yml does not hold: set_rule. Before: "
                + "{\"rule\":\"creeper\",\"world\":\"world\",\"state\":\"blocked\",\"source\":\"configured\",\"saved\":"
                + "\"blocked\"}. Now: {\"rule\":\"creeper\",\"world\":\"world\",\"state\":\"allowed\",\"source\":"
                + "\"configured\",\"saved\":\"blocked\"}."), log);

        Files.delete(inTheWay);
        Files.delete(inTheWay.getParent());
        change("creeper", "world", true);
        server.restart();
        assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
    }

    @Test
    void isOfferedWithFullAccessOnly() {
        assertEquals(List.of("status", "rules", "explain"), operations(ToolAccess.READ));
        assertEquals(List.of("status", "rules", "explain", "set_rule"), operations(ToolAccess.FULL));
        ToolFailure refusal = assertThrows(ToolFailure.class,
                () -> catalog.prepare("set_rule", Map.of("rule", "creeper", "world", "world", "allowed", true), ToolAccess.READ));
        assertEquals(ToolFailure.Code.FORBIDDEN, refusal.code());
    }

    private List<?> operations(ToolAccess access) {
        return ((List<?>) catalog.describe(access).get("operations")).stream()
                .map(operation -> ((Map<?, ?>) operation).get("name"))
                .toList();
    }

    private Map<?, ?> change(String rule, String world, boolean allowed) throws Exception {
        return apply(plan(rule, world, allowed), rule, world, allowed);
    }

    private Map<?, ?> plan(String rule, String world, Object allowed) throws Exception {
        return json(plans.propose(call(rule, world, allowed)));
    }

    private Map<?, ?> apply(Map<?, ?> plan, String rule, String world, boolean allowed) throws Exception {
        return json(plans.apply((String) plan.get("plan"), call(rule, world, allowed), false));
    }

    private ToolCatalog.Call call(String rule, String world, Object allowed) throws ToolFailure {
        return catalog.prepare("set_rule", ToolJson.object("rule", rule, "world", world, "allowed", allowed), ToolAccess.FULL);
    }

    private ToolFailure refused(ToolFailure.Code code, String message, String rule, String world, Object allowed) {
        ToolFailure refusal = assertThrows(ToolFailure.class, () -> plan(rule, world, allowed));
        assertEquals(code, refusal.code());
        assertTrue(refusal.getMessage().contains(message), refusal::getMessage);
        return refusal;
    }

    private static Map<String, String> setting(String rule, String world, String state, String source, String saved) {
        return Map.of("rule", rule, "world", world, "state", state, "source", source, "saved", saved);
    }

    private static Map<?, ?> json(Map<String, Object> answer) {
        return (Map<?, ?>) ToolJson.read(ToolJson.write(answer));
    }
}
