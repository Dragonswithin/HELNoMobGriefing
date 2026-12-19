package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.SulfurCube;
import org.bukkit.entity.Zombie;
import org.junit.jupiter.api.Test;

class NoMobGriefingListenerTest {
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

    private static <T extends Entity> T fakeEntity(Class<T> entityType) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> entityType.getSimpleName() + " proxy";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                };
            }
            return defaultValue(method.getReturnType());
        };
        Object proxy = Proxy.newProxyInstance(entityType.getClassLoader(), new Class<?>[] {entityType}, handler);
        return entityType.cast(proxy);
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
