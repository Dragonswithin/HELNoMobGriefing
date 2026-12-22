package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * Proves how {@link GriefingConfig} holds and changes the rules of each world: the cache that decides, the saves, the
 * worlds it knows, and that settings a server's file lacks take effect. What is written into the file is proved in
 * {@link ConfigSchemaTest}.
 */
class GriefingConfigTest {
    @Test
    void missingSettingsTakeEffectAtTheStartAndWhenAWorldLoads() {
        GriefingConfigFixture server = GriefingConfigFixture.started("config-version: 3\n", "world");

        assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertTrue(server.config().isAllowed("world", ProtectionKey.TNT));

        int saves = server.saves();
        server.config().addDefaultsForWorld("world_nether");

        assertEquals(true, server.file().get("worlds.world_nether.creeper"));
        assertTrue(server.config().isAllowed("world_nether", ProtectionKey.CREEPER));
        assertEquals(saves + 1, server.saves());
    }

    @Test
    void isAllowedReadsFromCacheUntilRebuilt() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                config-version: 3
                worlds:
                  world:
                    creeper: false
                """);
        GriefingConfig config = new GriefingConfig(() -> yaml, () -> {
        }, () -> List.of("world"));

        config.addDefaultsForLoadedWorlds();

        assertFalse(config.isAllowed("world", ProtectionKey.CREEPER));
        yaml.set("worlds.world.creeper", true);
        assertFalse(config.isAllowed("world", ProtectionKey.CREEPER));

        config.addDefaultsForLoadedWorlds();

        assertTrue(config.isAllowed("world", ProtectionKey.CREEPER));
    }

    @Test
    void setAllowedUpdatesConfigAndCache() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                config-version: 3
                worlds:
                  world:
                    creeper: true
                """);
        AtomicInteger saves = new AtomicInteger();
        GriefingConfig config = new GriefingConfig(() -> yaml, saves::incrementAndGet, () -> List.of("world"));
        config.addDefaultsForLoadedWorlds();
        saves.set(0);

        config.setAllowed("world", ProtectionKey.CREEPER, false);

        assertFalse(yaml.getBoolean("worlds.world.creeper"));
        assertFalse(config.isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(1, saves.get());
    }

    @Test
    void knownWorldNamesComeFromLoadedWorldsAndCache() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                config-version: 3
                worlds:
                  Custom:
                    creeper: false
                """);
        GriefingConfig config = new GriefingConfig(() -> yaml, () -> {
        }, () -> List.of("world"));

        config.addDefaultsForLoadedWorlds();

        assertEquals(List.of("world", "Custom"), config.getKnownWorldNames());
    }
}
