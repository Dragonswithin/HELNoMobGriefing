package io.github.dragonswithin.nomobgriefing;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;

/**
 * The griefing rules, in the order in which {@code config.yml}, {@code /nmg list} and the AI tools show them.
 * {@link GriefingConfig} decides per world whether a rule's griefing is allowed, and
 * {@link NoMobGriefingListener} stops it where it is not.
 *
 * <p>Each rule has the name that the settings file, the commands and the permission {@code nmg.<name>} use,
 * a short description that {@link ConfigDocumentation} writes beside its value in every server's file, and a
 * {@link RuleCoverage} that says in full what the listener stops under this rule and what it does not.
 */
public enum ProtectionKey {
    BLAZE("blaze", "Blaze fireball block ignition.",
            RuleCoverage.by("Blazes and the small fireballs that they shoot")
                    .stops(BlockIgniteEvent.class, "Fire that they light on blocks")
                    .leaves("Burning and damage to players, mobs and things that a fireball hits")
                    .leaves("Fire from the small fireballs of dispensers, and fire that spreads from other fire")),
    CREEPER("creeper", "Creeper explosion block damage and protected entity damage.",
            RuleCoverage.by("Creepers")
                    .stopsExplosion("Blocks that a creeper's explosion breaks")),
    DOOR("door", "Zombie door breaking.",
            RuleCoverage.by("Every mob that can break doors, such as zombies and vindicators")
                    .stops(EntityBreakDoorEvent.class, "Doors that a mob breaks down")
                    .leaves("Mobs that open and close doors, such as villagers")
                    .leaves("Doors that an explosion destroys, which belong to the rule for what explodes")),
    ENDER_DRAGON("enderdragon", "Ender dragon block destruction.",
            RuleCoverage.by("Ender dragons")
                    .stops(EntityExplodeEvent.class, "Blocks that a dragon breaks by flying into them")
                    .leaves("Harm to players and mobs from its body, its breath and its fireballs")
                    .leaves("Explosions of end crystals")),
    ENDERMAN("enderman", "Enderman block pickup and placement.",
            RuleCoverage.by("Endermen")
                    .stops(EntityChangeBlockEvent.class, "Blocks that an enderman picks up or puts down, "
                            + "and farmland that it tramples")
                    .leaves("Its attacks and its teleporting")),
    GHAST("ghast", "Ghast fireball block damage and protected entity damage.",
            RuleCoverage.by("Large fireballs: those of ghasts, also when a player hits one back, "
                            + "and any from a command or plugin")
                    .stopsExplosion("Blocks that the fireball's explosion breaks or sets on fire")
                    .leaves("The small fireballs of blazes and dispensers")),
    ITEM_PICKUP("item_pickup", "Mob item pickup, excluding villagers, armor stands, piglin gold, and sulfur cubes.",
            RuleCoverage.by("Every mob except villagers")
                    .stops(EntityPickupItemEvent.class, "Items on the ground that a mob picks up")
                    .leaves("Players, who can always pick up items")
                    .leaves("Villagers, which still collect crops and food")
                    .leaves("Gold ingots for piglins and all items for sulfur cubes, "
                            + "which belong to the rules piglin and sulfurcube")
                    .leaves("Hoppers, which still collect items")),
    PIGLIN("piglin", "Piglin gold ingot pickup for bartering.",
            RuleCoverage.by("Piglins, but not piglin brutes")
                    .stops(EntityPickupItemEvent.class, "Gold ingots on the ground that a piglin picks up to barter")
                    .leaves("Gold that a player hands to a piglin")
                    .leaves("Every other item, gold blocks and nuggets included, which belongs to the rule item_pickup")),
    RABBIT("rabbit", "Rabbit crop eating.",
            RuleCoverage.by("Rabbits")
                    .stops(EntityChangeBlockEvent.class, "Carrot crops that a rabbit eats")
                    .leaves("Crops that other mobs or players damage")),
    RAVAGER("ravager", "Ravager block destruction.",
            RuleCoverage.by("Ravagers")
                    .stops(EntityChangeBlockEvent.class, "Crops and leaves that a ravager walks through, "
                            + "and farmland that it tramples")
                    .leaves("Harm to players and mobs from its attacks and its roar")),
    SHEEP("sheep", "Sheep grass eating.",
            RuleCoverage.by("Sheep")
                    .stops(EntityChangeBlockEvent.class, "Grass that a sheep eats, and farmland that it tramples")
                    .leaves("Wool, which a sheep still grows back")),
    SILVERFISH("silverfish", "Silverfish entering and infesting blocks.",
            RuleCoverage.by("Silverfish")
                    .stops(EntityChangeBlockEvent.class, "Stone that a silverfish hides in, "
                            + "and infested blocks that it opens to call others")
                    .leaves("Silverfish that come out when a player breaks an infested block")),
    SNOW_GOLEM("snowgolem", "Snow golem snow trail formation.",
            RuleCoverage.by("Snow golems")
                    .stops(EntityBlockFormEvent.class, "Snow that a snow golem leaves where it walks")
                    .leaves("Its snowballs, and snow from the weather")),
    TNT("tnt", "Primed TNT block damage and protected entity damage.",
            RuleCoverage.by("Lit TNT, whoever or whatever lit it, players included")
                    .stopsExplosion("Blocks that the explosion breaks, and TNT blocks in reach that it would light")
                    .leaves("Minecarts with TNT, which belong to the rule tntminecart")),
    TNT_MINECART("tntminecart", "TNT minecart block damage and protected entity damage.",
            RuleCoverage.by("Minecarts with TNT, whoever or whatever sets them off, players included")
                    .stopsExplosion("Blocks that the explosion breaks, and TNT blocks in reach that it would light")
                    .leaves("Lit TNT blocks, which belong to the rule tnt")),
    TRAMPLING("trampling", "Farmland trampling.",
            RuleCoverage.by("Every mob, and players too")
                    .stops(EntityChangeBlockEvent.class, "Farmland that turns to dirt because a mob or a player lands on it")
                    .leaves("Farmland that dries out or gets a block on top")),
    TURTLE_EGG("turtle_egg", "Zombie turtle egg destruction.",
            RuleCoverage.by("Zombies, husks, drowned, zombie villagers and zombified piglins")
                    .stops(EntityInteractEvent.class, "Turtle eggs that they trample")
                    .leaves("Turtle eggs that players or other mobs trample")),
    WITHER("wither", "Wither and wither skull block damage and protected entity damage.",
            RuleCoverage.by("Withers and the skulls that they shoot")
                    .stopsExplosion("Blocks that the explosion at its spawn and its skulls break")
                    .stops(EntityChangeBlockEvent.class, "Blocks around its body that a wither breaks after it was hurt")
                    .leaves("Wither roses that appear where a wither kills a mob")),
    BREEZE("breeze", "Breeze-fired wind charge block interactions.",
            RuleCoverage.by("Wind charges that a breeze shoots")
                    .stopsWindBurst()
                    .leaves("Wind charges of players and dispensers")),
    SULFUR_CUBE("sulfurcube", "Sulfur Cube item pickup and explosion block damage.",
            RuleCoverage.by("Sulfur cubes")
                    .stopsExplosion("Blocks that the cube's explosion breaks or sets on fire")
                    .stops(EntityPickupItemEvent.class, "Items on the ground that a sulfur cube picks up, "
                            + "where Paper tells plugins about it")
                    .leaves("Items that it picks up on a Paper build that does not tell plugins, such as 26.3 build 277")
                    .leaves("Items that a player gives to it")),
    WEAVING("weaving", "Non-player entity Weaving effect cobweb creation.",
            RuleCoverage.by("Mobs with the Weaving effect, but not players")
                    .stops(EntityDeathEvent.class, "Cobwebs that such a mob leaves when it dies, "
                            + "because it loses the effect first")
                    .stops(EntityChangeBlockEvent.class, "Any other cobweb that such a mob would make")
                    .leaves("Cobwebs that a player with the effect leaves")),
    WIND_CHARGED("wind_charged", "Non-player entity Wind Charged burst effects.",
            RuleCoverage.by("Mobs with the Wind Charged effect, and wind charges that neither a player threw "
                            + "nor a breeze shot, such as those of dispensers")
                    .stops(EntityDeathEvent.class, "The burst when such a mob dies, because it loses the effect first")
                    .stopsWindBurst()
                    .leaves("Wind charges that players throw, and the burst of a player who dies with the effect")
                    .leaves("Wind charges of breezes, which belong to the rule breeze"));

    static final List<ProtectionKey> CONFIG_ORDER = Arrays.asList(values());

    private final String configKey;
    private final String description;
    private final RuleCoverage coverage;

    ProtectionKey(String configKey, String description, RuleCoverage coverage) {
        this.configKey = configKey;
        this.description = description;
        this.coverage = coverage;
    }

    /**
     * The rule's name in the settings file and in commands.
     *
     * @return the lower-case name, such as {@code item_pickup}
     */
    public String configKey() {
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

    /**
     * What the rule stops where it is blocked, and what it does not.
     *
     * @return the coverage, in words
     */
    public RuleCoverage coverage() {
        return coverage;
    }

    /**
     * Finds a rule by its name, ignoring case.
     *
     * @param key the name as typed
     * @return the rule, or empty for an unknown name
     */
    public static Optional<ProtectionKey> fromConfigKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return CONFIG_ORDER.stream()
                .filter(candidate -> candidate.configKey.equals(normalized))
                .findFirst();
    }
}
