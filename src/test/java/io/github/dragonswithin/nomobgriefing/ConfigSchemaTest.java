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
 * files of any version and without one, and the comments. A server attaches the bundled file as defaults, which
 * changes what Bukkit answers, so the tests of a server's file use {@link GriefingConfigFixture#loadedAsOnServer}. The
 * others start from a bare configuration, which no server has.
 */
class ConfigSchemaTest {
    @Test
    void aNewServerGetsTheSameWordsAsAnUpgradedOne() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer(GriefingConfigFixture.bundledFile());
        List<String> bundledHeader = config.options().getHeader();
        Map<String, List<String>> bundledComments = commentsWithoutBlankLines(config);

        ConfigSchema.upgrade(config, List.of("world"));

        assertEquals(config.options().getHeader(), bundledHeader);
        assertEquals(commentsWithoutBlankLines(config), bundledComments);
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
        return Stream.of("config-version", "worlds").collect(Collectors.toMap(path -> path,
                path -> config.getComments(path).stream().filter(Objects::nonNull).toList()));
    }

    @Test
    void aServersFileGetsItsMissingRulesAndWorldsAndKeepsItsChoices() throws Exception {
        List<String> loadedWorlds = List.of("world", "world_nether", "Custom");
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

        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString(config.saveToString());
        assertEquals(rulesBlocking("wither", "blaze", "tnt", "door", "enderdragon", "ghast"), rulesIn(file, "world"));
        assertEquals(rulesBlocking(), rulesIn(file, "world_nether"));
        assertEquals(rulesBlocking(), rulesIn(file, "Custom"));
        assertEquals(Set.copyOf(loadedWorlds), file.getConfigurationSection("worlds").getKeys(false));
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(config.saveToString()), loadedWorlds));
    }

    /** No whole number, or none at all. Rules outside {@code worlds}, as in older layouts, stay too and are not read. */
    @ParameterizedTest
    @ValueSource(strings = {"config-version: '3'\n", "config-version: abc\n", "config-version: [3]\n",
            "config-version: {is: 3}\n", "config-version: 3.5\n", "config-version: true\n", "config-version:\n", ""})
    void aServersFileKeepsItsChoicesWhateverItsVersionSays(String version) throws Exception {
        List<String> loadedWorlds = List.of("world", "world_nether");
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer(version + """
                mob:
                  creeper: false
                world_nether:
                  wither: false
                worlds:
                  world:
                    creeper: true
                    tnt: false
                    coppergolem: false
                  Custom:
                    sheep: false
                note: mine
                """);

        assertTrue(ConfigSchema.upgrade(config, loadedWorlds));

        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString(config.saveToString());
        assertEquals(3, file.get("config-version"));
        assertEquals(rulesBlocking("tnt", "door", "enderdragon", "enderman", "ghast", "wither"), rulesIn(file, "world"));
        assertEquals(rulesBlocking("sheep"), rulesIn(file, "Custom"));
        assertEquals(rulesBlocking(), rulesIn(file, "world_nether"));
        assertEquals(Set.of("world", "Custom", "world_nether"), file.getConfigurationSection("worlds").getKeys(false));
        assertEquals(false, file.get("mob.creeper"));
        assertEquals(false, file.get("world_nether.wither"));
        assertEquals("mine", file.get("note"));
        assertFalse(ConfigSchema.upgrade(GriefingConfigFixture.loadedAsOnServer(config.saveToString()), loadedWorlds));
    }

    @Test
    void anEmptyFileGetsTheLoadedWorldsWithTheirDefaults() {
        YamlConfiguration config = GriefingConfigFixture.loadedAsOnServer("");

        assertTrue(ConfigSchema.upgrade(config, List.of("world", "Custom")));

        assertEquals(3, config.get("config-version", null));
        assertEquals(rulesBlocking("creeper", "door", "enderdragon", "enderman", "ghast", "wither"), rulesIn(config, "world"));
        assertEquals(rulesBlocking(), rulesIn(config, "Custom"));
        assertEquals(List.of("world", "Custom"), ConfigSchema.configuredWorldNames(config));
    }

    private static Map<String, Object> rulesIn(YamlConfiguration file, String world) {
        ConfigurationSection rules = file.getConfigurationSection("worlds." + world);
        return rules == null ? Map.of() : rules.getValues(false);
    }

    private static Map<String, Object> rulesBlocking(String... blocked) {
        return ProtectionKey.CONFIG_ORDER.stream()
                .map(ProtectionKey::configKey)
                .collect(Collectors.toMap(rule -> rule, rule -> !List.of(blocked).contains(rule)));
    }

    @Test
    void upgradeAddsMissingNewKeysToExistingVersionedWorlds() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("""
                config-version: 2
                worlds:
                  world:
                    creeper: false
                    wither: false
                    coppergolem: false
                """);

        assertTrue(ConfigSchema.upgrade(config, List.of("world")));

        assertFalse(config.getBoolean("worlds.world.creeper"));
        assertFalse(config.getBoolean("worlds.world.wither"));
        assertTrue(config.getBoolean("worlds.world.breeze"));
        assertTrue(config.getBoolean("worlds.world.sulfurcube"));
        assertTrue(config.getBoolean("worlds.world.weaving"));
        assertTrue(config.getBoolean("worlds.world.wind_charged"));
        assertFalse(config.contains("worlds.world.coppergolem"));
        assertEquals(ConfigSchema.CURRENT_VERSION, config.getInt("config-version"));
    }

    @Test
    void currentVersionConfigKeepsExistingChoices() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("""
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

        assertTrue(config.getBoolean("worlds.world.creeper"));
        assertTrue(config.getBoolean("worlds.world.ghast"));
        assertTrue(config.getBoolean("worlds.world.wither"));
        assertFalse(config.getBoolean("worlds.Custom.creeper"));
        assertTrue(config.getBoolean("worlds.Custom.wither"));
        assertFalse(config.contains("worlds.world.coppergolem"));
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
