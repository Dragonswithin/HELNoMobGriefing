package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Checks migration, preservation of configured choices and agreement with the shipped world rules. */
class ConfigSchemaTest {
    @Test
    void unversionedConfigIsOverwrittenWithStandardDefaults() {
        YamlConfiguration config = new YamlConfiguration();

        assertTrue(ConfigSchema.upgrade(config, List.of("world")));

        assertEquals(ConfigSchema.CURRENT_VERSION, config.getInt("config-version"));
        assertFalse(config.getBoolean("worlds.world.creeper"));
        assertFalse(config.getBoolean("worlds.world.door"));
        assertFalse(config.getBoolean("worlds.world.enderdragon"));
        assertFalse(config.getBoolean("worlds.world.enderman"));
        assertFalse(config.getBoolean("worlds.world.ghast"));
        assertFalse(config.getBoolean("worlds.world.wither"));
        assertTrue(config.getBoolean("worlds.world.blaze"));
        assertTrue(config.getBoolean("worlds.world.breeze"));
        assertTrue(config.getBoolean("worlds.world.sulfurcube"));
        assertTrue(config.getBoolean("worlds.world.weaving"));
        assertTrue(config.getBoolean("worlds.world.wind_charged"));
        assertEquals(List.of("world", "world_nether", "world_the_end"), ConfigSchema.configuredWorldNames(config));
    }

    @Test
    void bundledAndGeneratedRulesAgreeForEveryWorld() throws Exception {
        YamlConfiguration generated = new YamlConfiguration();
        ConfigSchema.upgrade(generated, List.of());
        try (var reader = new java.io.InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), java.nio.charset.StandardCharsets.UTF_8)) {
            YamlConfiguration bundled = new YamlConfiguration();
            bundled.load(reader);
            assertEquals(ConfigSchema.configuredWorldNames(generated), ConfigSchema.configuredWorldNames(bundled));
            for (String world : ConfigSchema.configuredWorldNames(generated)) {
                for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
                    String path = ConfigSchema.path(world, key);
                    assertEquals(generated.get(path), bundled.get(path), path);
                }
            }
        }
    }

    @Test
    void legacyTopLevelWorldSectionsAreOverwritten() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("""
                world:
                  creeper: true
                  enderman: true
                  item_pickup: false
                Creative:
                  wither: false
                """);

        assertTrue(ConfigSchema.upgrade(config, List.of("world", "Creative")));

        assertFalse(config.isConfigurationSection("world"));
        assertFalse(config.isConfigurationSection("Creative"));
        assertFalse(config.getBoolean("worlds.world.creeper"));
        assertFalse(config.getBoolean("worlds.world.enderman"));
        assertTrue(config.getBoolean("worlds.world.item_pickup"));
        assertTrue(config.getBoolean("worlds.Creative.wither"));
        assertTrue(config.getBoolean("worlds.world.breeze"));
        assertTrue(config.getBoolean("worlds.Creative.sulfurcube"));
        assertEquals(ConfigSchema.CURRENT_VERSION, config.getInt("config-version"));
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
