package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.base.Functions;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.BreezeWindCharge;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LeashHitch;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Painting;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.SulfurCube;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.BlockProjectileSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Proves whom and what {@link NoMobGriefingListener} stops when a world blocks one rule, with real events in which
 * every entity, block and world is a proxy. What {@link RuleCoverage} says about players, villagers, living targets
 * and the projectiles of players and dispensers rests on these tests. Mobs with a potion effect are not covered
 * here, because Bukkit has no effect types without a server; {@link RuleCoverageTest} checks their events only.
 */
class NoMobGriefingListenerTest {
    /** Not {@code world}, in which six rules are blocked by default. The dot must not matter. */
    private static final World WORLD = fake(World.class, Map.of("getName", "lobby.1"));
    /** Holds the settings, which every event gets anew. */
    @TempDir
    private static Path folder;

    @ParameterizedTest
    @MethodSource("explosions")
    void explosionRulesKeepBlocksAndThingsButNotTheLiving(ProtectionKey rule, Class<? extends Entity> source) {
        ProtectionKey otherRule = rule == ProtectionKey.TNT ? ProtectionKey.CREEPER : ProtectionKey.TNT;
        Entity exploding = fakeEntity(source);

        EntityExplodeEvent explosion = handled(rule, explosion(exploding));
        assertTrue(explosion.blockList().isEmpty());
        assertFalse(explosion.isCancelled());
        assertFalse(handled(otherRule, explosion(exploding)).blockList().isEmpty());

        for (Class<? extends Entity> thing : List.of(ArmorStand.class, Item.class, EnderCrystal.class, ItemFrame.class)) {
            assertTrue(stops(rule, damage(exploding, fakeEntity(thing))), thing::getSimpleName);
            assertFalse(stops(otherRule, damage(exploding, fakeEntity(thing))), thing::getSimpleName);
        }
        for (Class<? extends Entity> living : List.of(Player.class, Cow.class, Zombie.class)) {
            assertFalse(stops(rule, damage(exploding, fakeEntity(living))), living::getSimpleName);
        }
        for (Class<? extends Hanging> hanging : List.of(Painting.class, ItemFrame.class, LeashHitch.class)) {
            assertTrue(stops(rule, new HangingBreakByEntityEvent(fakeEntity(hanging), exploding, fake(DamageSource.class))));
        }
    }

    private static Stream<Arguments> explosions() {
        return Stream.of(
                Arguments.of(ProtectionKey.CREEPER, Creeper.class),
                Arguments.of(ProtectionKey.GHAST, LargeFireball.class),
                Arguments.of(ProtectionKey.TNT, TNTPrimed.class),
                Arguments.of(ProtectionKey.TNT_MINECART, ExplosiveMinecart.class),
                Arguments.of(ProtectionKey.WITHER, Wither.class),
                Arguments.of(ProtectionKey.WITHER, WitherSkull.class),
                Arguments.of(ProtectionKey.SULFUR_CUBE, SulfurCube.class)
        );
    }

    @Test
    void enderDragonRuleKeepsBlocksAndEndCrystalsHaveNoRule() {
        assertTrue(handled(ProtectionKey.ENDER_DRAGON, explosion(fakeEntity(EnderDragon.class))).blockList().isEmpty());
        for (ProtectionKey rule : ProtectionKey.values()) {
            assertFalse(handled(rule, explosion(fakeEntity(EnderCrystal.class))).blockList().isEmpty(), rule::configKey);
        }
    }

    @Test
    void windBurstsStopAsAWholeAndFollowWhoShotTheCharge() {
        Entity breeze = fake(BreezeWindCharge.class, Map.of("getShooter", fakeEntity(Breeze.class)));
        Entity dispenser = fake(WindCharge.class, Map.of("getShooter", fake(BlockProjectileSource.class)));
        Entity player = fake(WindCharge.class, Map.of("getShooter", fakeEntity(Player.class)));

        assertTrue(stops(ProtectionKey.BREEZE, explosion(breeze)));
        assertFalse(stops(ProtectionKey.WIND_CHARGED, explosion(breeze)));
        assertTrue(stops(ProtectionKey.WIND_CHARGED, explosion(dispenser)));
        assertFalse(stops(ProtectionKey.BREEZE, explosion(dispenser)));
        assertFalse(stops(ProtectionKey.WIND_CHARGED, explosion(player)));
        assertFalse(stops(ProtectionKey.BREEZE, explosion(player)));
    }

    @Test
    void itemPickupRuleStopsMobsButNotPlayersOrVillagers() {
        assertTrue(stops(ProtectionKey.ITEM_PICKUP, pickup(Zombie.class, Material.DIRT)));
        assertFalse(stops(ProtectionKey.ITEM_PICKUP, pickup(Player.class, Material.DIRT)));
        assertFalse(stops(ProtectionKey.ITEM_PICKUP, pickup(Villager.class, Material.WHEAT)));

        assertTrue(stops(ProtectionKey.PIGLIN, pickup(Piglin.class, Material.GOLD_INGOT)));
        assertFalse(stops(ProtectionKey.ITEM_PICKUP, pickup(Piglin.class, Material.GOLD_INGOT)));
        assertFalse(stops(ProtectionKey.PIGLIN, pickup(Piglin.class, Material.GOLD_NUGGET)));
        assertTrue(stops(ProtectionKey.ITEM_PICKUP, pickup(Piglin.class, Material.GOLD_NUGGET)));
        assertFalse(stops(ProtectionKey.PIGLIN, pickup(PiglinBrute.class, Material.GOLD_INGOT)));

        assertTrue(stops(ProtectionKey.SULFUR_CUBE, pickup(SulfurCube.class, Material.DIRT)));
        assertFalse(stops(ProtectionKey.ITEM_PICKUP, pickup(SulfurCube.class, Material.DIRT)));
    }

    @Test
    void tramplingRuleStopsMobsAndPlayersOnFarmlandOnly() {
        assertTrue(stops(ProtectionKey.TRAMPLING, change(Zombie.class, Material.FARMLAND)));
        assertTrue(stops(ProtectionKey.TRAMPLING, change(Player.class, Material.FARMLAND)));
        assertFalse(stops(ProtectionKey.TRAMPLING, change(Sheep.class, Material.GRASS_BLOCK)));
    }

    @Test
    void rulesForMobsThatChangeBlocksStopThatMobOnAnyBlock() {
        Map<ProtectionKey, Class<? extends Entity>> mobs = Map.of(
                ProtectionKey.ENDERMAN, Enderman.class,
                ProtectionKey.RABBIT, Rabbit.class,
                ProtectionKey.RAVAGER, Ravager.class,
                ProtectionKey.SHEEP, Sheep.class,
                ProtectionKey.SILVERFISH, Silverfish.class,
                ProtectionKey.WITHER, Wither.class
        );
        mobs.forEach((rule, mob) -> {
            assertTrue(stops(rule, change(mob, Material.GRASS_BLOCK)), rule::configKey);
            assertTrue(stops(rule, change(mob, Material.FARMLAND)), rule::configKey);
            assertFalse(stops(rule, change(Zombie.class, Material.FARMLAND)), rule::configKey);
        });

        assertTrue(stops(ProtectionKey.SNOW_GOLEM,
                new EntityBlockFormEvent(fakeEntity(Snowman.class), block(Material.AIR), fake(BlockState.class))));
    }

    @Test
    void doorRuleStopsEveryMobAndTurtleEggRuleOnlyZombies() {
        for (Class<? extends LivingEntity> mob : List.of(Zombie.class, Vindicator.class)) {
            assertTrue(stops(ProtectionKey.DOOR,
                    new EntityBreakDoorEvent(fakeEntity(mob), block(Material.OAK_DOOR), fake(BlockData.class))));
        }
        for (Class<? extends Entity> zombie : List.of(
                Zombie.class, Husk.class, Drowned.class, ZombieVillager.class, PigZombie.class)) {
            assertTrue(stops(ProtectionKey.TURTLE_EGG, new EntityInteractEvent(fakeEntity(zombie), block(Material.TURTLE_EGG))));
        }
        assertFalse(stops(ProtectionKey.TURTLE_EGG, new EntityInteractEvent(fakeEntity(Cow.class), block(Material.TURTLE_EGG))));
    }

    @Test
    void blazeRuleStopsFireFromBlazesButNotFromDispensers() {
        Entity ofBlaze = fake(SmallFireball.class, Map.of("getShooter", fakeEntity(Blaze.class)));
        Entity ofDispenser = fake(SmallFireball.class, Map.of("getShooter", fake(BlockProjectileSource.class)));

        assertTrue(stops(ProtectionKey.BLAZE, fire(ofBlaze)));
        assertFalse(stops(ProtectionKey.BLAZE, fire(ofDispenser)));
        assertFalse(stops(ProtectionKey.BLAZE, fire(null)));
    }

    @Test
    void piglinGoldPickupUsesPiglinRuleInsteadOfGenericItemPickup() {
        assertTrue(NoMobGriefingListener.usesDedicatedPickupRule(fakeEntity(Piglin.class), Material.GOLD_INGOT));
        assertFalse(NoMobGriefingListener.usesDedicatedPickupRule(fakeEntity(Piglin.class), Material.IRON_INGOT));
    }

    @Test
    void sulfurCubePickupUsesSulfurCubeRuleInsteadOfGenericItemPickup() {
        assertTrue(NoMobGriefingListener.usesDedicatedPickupRule(fakeEntity(SulfurCube.class), Material.DIRT));
    }

    @Test
    void otherMobPickupStillUsesGenericItemPickupRule() {
        assertFalse(NoMobGriefingListener.usesDedicatedPickupRule(fakeEntity(Zombie.class), Material.GOLD_INGOT));
    }

    private static boolean stops(ProtectionKey blocked, Event event) {
        return ((Cancellable) handled(blocked, event)).isCancelled();
    }

    /** Passes an event to the listener's handlers as a server does, in a world that blocks one rule. */
    private static <E extends Event> E handled(ProtectionKey blocked, E event) {
        GriefingConfig config = GriefingConfigFixture.startedIn(folder,
                "config-version: 3\nworlds:\n  lobby.1:\n    " + blocked.configKey() + ": false\n", "lobby.1").config();
        NoMobGriefingListener listener = new NoMobGriefingListener(config);
        for (Method handler : NoMobGriefingListener.class.getDeclaredMethods()) {
            if (handler.isAnnotationPresent(EventHandler.class) && handler.getParameterTypes()[0].isInstance(event)
                    && !(event instanceof Cancellable stopped && stopped.isCancelled())) {
                try {
                    handler.invoke(listener, event);
                } catch (ReflectiveOperationException broken) {
                    throw new AssertionError(handler.getName(), broken);
                }
            }
        }
        return event;
    }

    private static EntityExplodeEvent explosion(Entity source) {
        return new EntityExplodeEvent(source, new Location(WORLD, 0, 64, 0),
                new ArrayList<>(List.of(block(Material.STONE))), 1F, ExplosionResult.DESTROY);
    }

    /** Uses the deprecated modifiers, because the event's other constructors need a server. */
    @SuppressWarnings("deprecation")
    private static EntityDamageByEntityEvent damage(Entity source, Entity target) {
        return new EntityDamageByEntityEvent(source, target, DamageCause.ENTITY_EXPLOSION, fake(DamageSource.class),
                new EnumMap<>(Map.of(DamageModifier.BASE, 1D)),
                new EnumMap<>(Map.of(DamageModifier.BASE, Functions.constant(0D))), false);
    }

    private static EntityChangeBlockEvent change(Class<? extends Entity> mob, Material block) {
        return new EntityChangeBlockEvent(fakeEntity(mob), block(block), fake(BlockData.class));
    }

    private static EntityPickupItemEvent pickup(Class<? extends LivingEntity> mob, Material type) {
        ItemStack stack = new ItemStack() {
            @Override
            public Material getType() {
                return type;
            }
        };
        return new EntityPickupItemEvent(fakeEntity(mob), fake(Item.class, Map.of("getItemStack", stack)), 0);
    }

    private static BlockIgniteEvent fire(Entity source) {
        return new BlockIgniteEvent(block(Material.AIR), BlockIgniteEvent.IgniteCause.FIREBALL, source);
    }

    private static Block block(Material type) {
        return fake(Block.class, Map.of("getType", type, "getWorld", WORLD));
    }

    private static <T extends Entity> T fakeEntity(Class<T> entityType) {
        return fake(entityType, Map.of("getWorld", WORLD));
    }

    private static <T> T fake(Class<T> type) {
        return fake(type, Map.of());
    }

    /** An object that gives these answers by method name, and nothing, zero or false to everything else. */
    private static <T> T fake(Class<T> type, Map<String, Object> answers) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> type.getSimpleName() + " proxy";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                };
            }
            return answers.getOrDefault(method.getName(), defaultValue(method.getReturnType()));
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    private static Object defaultValue(Class<?> returnType) {
        if (!returnType.isPrimitive() || returnType == void.class) {
            return null;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == char.class) {
            return '\0';
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0F;
        }
        return 0D;
    }
}
