package io.github.dragonswithin.nomobgriefing;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

enum ProtectionKey {
    BLAZE("blaze", "Blaze fireball block ignition."),
    CREEPER("creeper", "Creeper explosion block damage and protected entity damage."),
    DOOR("door", "Zombie door breaking."),
    ENDER_DRAGON("enderdragon", "Ender dragon block destruction."),
    ENDERMAN("enderman", "Enderman block pickup and placement."),
    GHAST("ghast", "Ghast fireball block damage and protected entity damage."),
    ITEM_PICKUP("item_pickup", "Mob item pickup, excluding villagers, armor stands, piglin gold, and sulfur cubes."),
    PIGLIN("piglin", "Piglin gold ingot pickup for bartering."),
    RABBIT("rabbit", "Rabbit crop eating."),
    RAVAGER("ravager", "Ravager block destruction."),
    SHEEP("sheep", "Sheep grass eating."),
    SILVERFISH("silverfish", "Silverfish entering and infesting blocks."),
    SNOW_GOLEM("snowgolem", "Snow golem snow trail formation."),
    TNT("tnt", "Primed TNT block damage and protected entity damage."),
    TNT_MINECART("tntminecart", "TNT minecart block damage and protected entity damage."),
    TRAMPLING("trampling", "Farmland trampling."),
    TURTLE_EGG("turtle_egg", "Zombie turtle egg destruction."),
    WITHER("wither", "Wither and wither skull block damage and protected entity damage."),
    BREEZE("breeze", "Breeze-fired wind charge block interactions."),
    SULFUR_CUBE("sulfurcube", "Sulfur Cube item pickup and explosion block damage."),
    WEAVING("weaving", "Non-player entity Weaving effect cobweb creation."),
    WIND_CHARGED("wind_charged", "Non-player entity Wind Charged burst effects.");

    static final List<ProtectionKey> CONFIG_ORDER = Arrays.asList(values());

    private final String configKey;
    private final String description;

    ProtectionKey(String configKey, String description) {
        this.configKey = configKey;
        this.description = description;
    }

    String configKey() {
        return configKey;
    }

    String permission() {
        return "nmg." + configKey;
    }

    String displayName() {
        return configKey.replace('_', ' ');
    }

    String description() {
        return description;
    }

    static Optional<ProtectionKey> fromConfigKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return CONFIG_ORDER.stream()
                .filter(candidate -> candidate.configKey.equals(normalized))
                .findFirst();
    }
}
