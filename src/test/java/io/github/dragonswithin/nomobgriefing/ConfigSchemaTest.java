package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Proves what {@link ConfigSchema} adds to, removes from and keeps in a {@code config.yml}: missing worlds and rules,
 * files of any version and without one, and the access of the AI tools. The comments are proved in
 * {@link ConfigDocumentationTest}.
 */
class ConfigSchemaTest {
    @Test
    void aFileFromBeforeTheAiToolsKeepsEveryChoiceAndGetsThemOff() {
        YamlConfiguration choices = theOppositeOfEveryDefault();
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer(choices.saveToString());
        assertFalse(config.isSet("ai-tools"));

        assertTrue(ConfigSchema.upgrade(config, List.of("world", "Custom")));

        assertEquals("off", ConfigSchema.aiToolsAccess(config));
        assertEquals(3, ConfigSchema.version(config));
        assertEquals(choices.getConfigurationSection("worlds").getValues(true).entrySet().stream()
                        .filter(choice -> choice.getValue() instanceof Boolean).toList(),
                written(config).getConfigurationSection("worlds").getValues(true).entrySet().stream()
                        .filter(choice -> choice.getValue() instanceof Boolean).toList());

        String saved = config.saveToString();
        assertTrue(saved.contains("# What an AI assistant on this computer may do with this plugin."));
        assertTrue(saved.contains("\nai-tools:\n  access: 'off'\n"));
        YamlConfiguration nextStart = GriefingConfigFixture.loadedAsOnServer(saved);
        assertFalse(ConfigSchema.upgrade(nextStart, List.of("world", "Custom")));
        assertEquals(saved, nextStart.saveToString());
    }

    @Test
    void anOlderVersionGetsTheAiToolsOffToo() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("""
                config-version: 2
                worlds:
                  world:
                    creeper: true
                    coppergolem: false
                """);

        assertTrue(ConfigSchema.upgrade(config, List.of("world")));

        assertEquals("off", ConfigSchema.aiToolsAccess(config));
        assertTrue(written(config).getBoolean("worlds.world.creeper"));
        assertFalse(written(config).isSet("worlds.world.coppergolem"));
        assertEquals(3, ConfigSchema.version(config));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ai-tools:\n  access: read\n", "ai-tools:\n  access: full\n", "ai-tools:\n  access: everything\n",
            "ai-tools: false\n", "ai-tools: full\n"})
    void whatTheOwnerWroteForTheAiToolsStays(String choice) {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("config-version: 3\n" + choice);

        ConfigSchema.upgrade(config, List.of("world"));

        String saved = config.saveToString();
        assertTrue(saved.contains("\n" + choice), saved);
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(saved), List.of("world")));
    }

    /** Without quotes, YAML reads {@code off} as false. The file still says one of the three words afterwards. */
    @ParameterizedTest
    @ValueSource(strings = {"ai-tools:\n", "ai-tools: {}\n", "ai-tools:\n  access:\n", "ai-tools:\n  access: off\n"})
    void nothingAndOffWithoutQuotesAreWrittenAsOff(String choice) {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("config-version: 3\n" + choice);

        assertTrue(ConfigSchema.upgrade(config, List.of("world")));

        assertEquals("off", ConfigSchema.aiToolsAccess(config));
        String saved = config.saveToString();
        assertTrue(saved.contains("\nai-tools:\n  access: 'off'\n"), saved);
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(saved), List.of("world")));
    }

    @Test
    void aNewServerGetsTheAiToolsOffAndTheSameWordsAsAnUpgradedOne() {
        YamlConfiguration bundled = GriefingConfigFixture.loadedAsOnServer(GriefingConfigFixture.bundledFile());
        YamlConfiguration upgraded = GriefingConfigFixture.loadedAsOnServer("");

        ConfigSchema.upgrade(upgraded, List.of("world"));

        assertEquals("off", ConfigSchema.aiToolsAccess(bundled));
        assertEquals("off", ConfigSchema.aiToolsAccess(upgraded));
        assertEquals(upgraded.options().getHeader(), bundled.options().getHeader());
        assertEquals(commentsWithoutBlankLines(upgraded), commentsWithoutBlankLines(bundled));
    }

    /** A new server starts with the bundled rules, and a world that comes later gets the defaults of the code. */
    @Test
    void theBundledRulesAreTheDefaultsOfEveryWorld() {
        YamlConfiguration bundled = GriefingConfigFixture.loadedAsOnServer(GriefingConfigFixture.bundledFile());
        YamlConfiguration generated = GriefingConfigFixture.loadedAsOnServer("");
        List<String> worlds = ConfigSchema.configuredWorldNames(bundled);

        ConfigSchema.upgrade(generated, worlds);

        assertEquals(List.of("world", "world_nether", "world_the_end"), worlds);
        for (String world : worlds) {
            assertEquals(rulesIn(generated, world), rulesIn(bundled, world), world);
        }
    }

    private static Map<String, List<String>> commentsWithoutBlankLines(YamlConfiguration config) {
        return Stream.of("config-version", "worlds", "ai-tools").collect(Collectors.toMap(path -> path,
                path -> config.getComments(path).stream().filter(Objects::nonNull).toList()));
    }

    @Test
    void aServersFileGetsItsMissingRulesAndWorldsAndKeepsItsChoices() {
        List<String> loadedWorlds = List.of("world", "world_nether", "Museum");
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("""
                config-version: 3
                worlds:
                  world:
                    creeper: true
                    enderman: true
                    wither: false
                    blaze: false
                    tnt: false
                    sheep: true
                """);

        assertTrue(ConfigSchema.upgrade(config, loadedWorlds));

        YamlConfiguration file = written(config);
        assertEquals(rulesBlocking("wither", "blaze", "tnt", "door", "enderdragon", "ghast"), rulesIn(file, "world"));
        assertEquals(rulesBlocking(), rulesIn(file, "world_nether"));
        assertEquals(rulesBlocking(), rulesIn(file, "Museum"));
        assertEquals(Set.copyOf(loadedWorlds), file.getConfigurationSection("worlds").getKeys(false));
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(config.saveToString()), loadedWorlds));
    }

    /** No whole number, or none at all. The rules of the old layout at the top level stay too, and are not read. */
    @ParameterizedTest
    @ValueSource(strings = {"config-version: '3'\n", "config-version: abc\n", "config-version: [3]\n",
            "config-version: {is: 3}\n", "config-version: 3.5\n", "config-version: true\n", "config-version:\n", ""})
    void aServersFileKeepsItsChoicesWhateverItsVersionSays(String version) {
        List<String> loadedWorlds = List.of("world", "Garden");
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer(version + """
                Garden:
                  wither: false
                worlds:
                  world:
                    creeper: true
                    tnt: false
                    coppergolem: false
                  Museum:
                    sheep: false
                ai-tools:
                  access: read
                note: mine
                """);

        assertTrue(ConfigSchema.upgrade(config, loadedWorlds));

        YamlConfiguration file = written(config);
        assertEquals(3, file.get("config-version"));
        assertEquals(rulesBlocking("tnt", "door", "enderdragon", "enderman", "ghast", "wither"), rulesIn(file, "world"));
        assertEquals(rulesBlocking("sheep"), rulesIn(file, "Museum"));
        assertEquals(rulesBlocking(), rulesIn(file, "Garden"));
        assertEquals(Set.of("world", "Museum", "Garden"), file.getConfigurationSection("worlds").getKeys(false));
        assertEquals(false, file.get("Garden.wither"));
        assertEquals("read", file.get("ai-tools.access"));
        assertEquals("mine", file.get("note"));
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(config.saveToString()), loadedWorlds));
    }

    /** What the file holds after the upgrade. */
    private static YamlConfiguration written(YamlConfiguration config) {
        return GriefingConfigFixture.loaded(config.saveToString());
    }

    private static Map<String, Object> rulesIn(YamlConfiguration file, String world) {
        ConfigurationSection rules = file.getConfigurationSection("worlds").getConfigurationSection(world);
        return rules == null ? Map.of() : rules.getValues(false);
    }

    private static Map<String, Object> rulesBlocking(String... blocked) {
        return ProtectionKey.CONFIG_ORDER.stream()
                .map(ProtectionKey::configKey)
                .collect(Collectors.toMap(rule -> rule, rule -> !List.of(blocked).contains(rule)));
    }

    /** A complete version 3 file without {@code ai-tools}, in which a default that replaced any choice would show. */
    private static YamlConfiguration theOppositeOfEveryDefault() {
        YamlConfiguration defaults = GriefingConfigFixture.loaded(GriefingConfigFixture.bundledFile());
        Set<String> worlds = defaults.getConfigurationSection("worlds").getKeys(false);
        YamlConfiguration choices = new YamlConfiguration();
        choices.set("config-version", 3);
        for (ProtectionKey rule : ProtectionKey.values()) {
            for (String world : worlds) {
                String path = GriefingConfig.path(world, rule);
                choices.set(path, !defaults.getBoolean(path));
            }
            choices.set(GriefingConfig.path("Custom", rule), false);
        }
        return choices;
    }

    @Test
    void anEmptyFileGetsTheLoadedWorldsWithTheirDefaults() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("");

        assertTrue(ConfigSchema.upgrade(config, List.of("world", "Museum")));

        assertEquals(3, ConfigSchema.version(config));
        assertEquals("off", ConfigSchema.aiToolsAccess(config));
        assertEquals(rulesBlocking("creeper", "door", "enderdragon", "enderman", "ghast", "wither"), rulesIn(config, "world"));
        assertEquals(rulesBlocking(), rulesIn(config, "Museum"));
        assertEquals(List.of("world", "Museum"), ConfigSchema.configuredWorldNames(config));
    }

    @Test
    void upgradeAddsMissingNewKeysToExistingVersionedWorlds() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("""
                config-version: 2
                worlds:
                  world:
                    creeper: false
                    wither: false
                    coppergolem: false
                """);

        assertTrue(ConfigSchema.upgrade(config, List.of("world")));

        YamlConfiguration file = written(config);
        assertFalse(file.getBoolean("worlds.world.creeper"));
        assertFalse(file.getBoolean("worlds.world.wither"));
        assertTrue(file.getBoolean("worlds.world.breeze"));
        assertTrue(file.getBoolean("worlds.world.sulfurcube"));
        assertTrue(file.getBoolean("worlds.world.weaving"));
        assertTrue(file.getBoolean("worlds.world.wind_charged"));
        assertFalse(file.contains("worlds.world.coppergolem"));
        assertEquals(ConfigSchema.CURRENT_VERSION, file.getInt("config-version"));
    }

    @Test
    void currentVersionConfigKeepsExistingChoices() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("""
                config-version: 3
                worlds:
                  world:
                    creeper: true
                    ghast: true
                    wither: true
                  Custom:
                    creeper: false
                """);

        assertTrue(ConfigSchema.upgrade(config, List.of("world", "Custom")));

        YamlConfiguration file = written(config);
        assertTrue(file.getBoolean("worlds.world.creeper"));
        assertTrue(file.getBoolean("worlds.world.ghast"));
        assertTrue(file.getBoolean("worlds.world.wither"));
        assertFalse(file.getBoolean("worlds.Custom.creeper"));
        assertTrue(file.getBoolean("worlds.Custom.wither"));
        assertFalse(file.contains("worlds.world.coppergolem"));
        assertFalse(ConfigSchema.upgrade(config, List.of("world", "Custom")));
    }

    @Test
    void generatedConfigIsSelfDocumenting() {
        YamlConfiguration config = new YamlConfiguration();

        ConfigSchema.upgrade(config, List.of("world"));

        String yaml = config.saveToString();
        assertTrue(yaml.contains("true allows the vanilla mob/entity behavior."));
        assertTrue(yaml.contains("false blocks only that specific mob/entity behavior in that world."));
        assertTrue(yaml.contains("Blaze fireball block ignition."));
        assertTrue(yaml.contains("Breeze-fired wind charge block interactions."));
        assertTrue(yaml.contains("Config schema version."));
    }
}
