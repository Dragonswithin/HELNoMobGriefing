package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Player;
import org.bukkit.entity.SulfurCube;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

/**
 * Proves whom {@link NoMobGriefingListener} stops from picking up which items when a world blocks one rule, with real
 * events in which every entity, item and world is a proxy. The other rules are not covered here.
 */
class NoMobGriefingListenerTest {
    /** Any name but {@code world}, in which six rules are blocked by default. */
    private static final World WORLD = fake(World.class, Map.of("getName", "Custom"));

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

    private static boolean stops(ProtectionKey blocked, EntityPickupItemEvent event) {
        return handled(blocked, event).isCancelled();
    }

    /** Passes an event to the listener's handlers as a server does, in a world that blocks one rule. */
    private static EntityPickupItemEvent handled(ProtectionKey blocked, EntityPickupItemEvent event) {
        GriefingConfig config = GriefingConfigFixture.started(
                "config-version: 3\nworlds:\n  Custom:\n    " + blocked.configKey() + ": false\n", "Custom").config();
        NoMobGriefingListener listener = new NoMobGriefingListener(config);
        for (Method handler : NoMobGriefingListener.class.getDeclaredMethods()) {
            if (handler.isAnnotationPresent(EventHandler.class) && handler.getParameterTypes()[0].isInstance(event)
                    && !event.isCancelled()) {
                try {
                    handler.invoke(listener, event);
                } catch (ReflectiveOperationException broken) {
                    throw new AssertionError(handler.getName(), broken);
                }
            }
        }
        return event;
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

    private static <T extends Entity> T fakeEntity(Class<T> entityType) {
        return fake(entityType, Map.of("getWorld", WORLD));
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
