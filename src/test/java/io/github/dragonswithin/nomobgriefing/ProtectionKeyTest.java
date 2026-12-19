package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ProtectionKeyTest {
    @Test
    void configKeysMatchTheLivePluginSchema() {
        assertEquals(List.of(
                "blaze",
                "creeper",
                "door",
                "enderdragon",
                "enderman",
                "ghast",
                "item_pickup",
                "piglin",
                "rabbit",
                "ravager",
                "sheep",
                "silverfish",
                "snowgolem",
                "tnt",
                "tntminecart",
                "trampling",
                "turtle_egg",
                "wither",
                "breeze",
                "sulfurcube",
                "weaving",
                "wind_charged"
        ), ProtectionKey.CONFIG_ORDER.stream().map(ProtectionKey::configKey).toList());
    }

    @Test
    void configKeysResolveCaseInsensitively() {
        assertEquals(ProtectionKey.TURTLE_EGG, ProtectionKey.fromConfigKey("TURTLE_EGG").orElseThrow());
        assertEquals(ProtectionKey.ENDER_DRAGON, ProtectionKey.fromConfigKey("enderdragon").orElseThrow());
        assertTrue(ProtectionKey.fromConfigKey("unknown").isEmpty());
    }

    @Test
    void configPathsAreWorldScoped() {
        assertEquals("worlds.world.creeper", GriefingConfig.path("world", ProtectionKey.CREEPER));
        assertEquals("worlds.CustomWorld.item_pickup", GriefingConfig.path("CustomWorld", ProtectionKey.ITEM_PICKUP));
    }
}
