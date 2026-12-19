package io.github.dragonswithin.nomobgriefing;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

final class GriefingConfig {
    private final Supplier<FileConfiguration> configSupplier;
    private final Runnable saveConfig;
    private final Supplier<List<String>> loadedWorldNames;
    private final Map<String, EnumMap<ProtectionKey, Boolean>> allowedByWorld = new LinkedHashMap<>();

    GriefingConfig(NoMobGriefing plugin) {
        this(
                plugin::getConfig,
                plugin::saveConfig,
                () -> plugin.getServer().getWorlds().stream()
                        .map(World::getName)
                        .toList()
        );
    }

    GriefingConfig(
            Supplier<FileConfiguration> configSupplier,
            Runnable saveConfig,
            Supplier<List<String>> loadedWorldNames
    ) {
        this.configSupplier = configSupplier;
        this.saveConfig = saveConfig;
        this.loadedWorldNames = loadedWorldNames;
    }

    void addDefaultsForLoadedWorlds() {
        FileConfiguration config = config();
        List<String> worldNames = loadedWorldNames.get();
        boolean changed = ConfigSchema.upgrade(config, worldNames);
        rebuildCache(config);
        if (changed) {
            saveConfig.run();
        }
    }

    void addDefaultsForWorld(World world) {
        addDefaultsForWorld(world.getName());
    }

    void addDefaultsForWorld(String worldName) {
        FileConfiguration config = config();
        if (ConfigSchema.ensureWorld(config, worldName)) {
            saveConfig.run();
        }
        cacheWorld(config, worldName);
    }

    boolean isAllowed(World world, ProtectionKey key) {
        return isAllowed(world.getName(), key);
    }

    boolean isAllowed(String worldName, ProtectionKey key) {
        EnumMap<ProtectionKey, Boolean> worldSettings = allowedByWorld.get(worldName);
        if (worldSettings == null) {
            return true;
        }
        return worldSettings.getOrDefault(key, true);
    }

    void setAllowed(World world, ProtectionKey key, boolean allowed) {
        setAllowed(world.getName(), key, allowed);
    }

    void setAllowed(String worldName, ProtectionKey key, boolean allowed) {
        FileConfiguration config = config();
        ConfigSchema.ensureWorld(config, worldName);
        config.set(path(worldName, key), allowed);
        cacheWorld(config, worldName);
        saveConfig.run();
    }

    List<String> getKnownWorldNames() {
        Set<String> names = new LinkedHashSet<>();
        names.addAll(loadedWorldNames.get());
        names.addAll(allowedByWorld.keySet());
        return List.copyOf(names);
    }

    Optional<String> findKnownWorldName(String requestedWorldName) {
        return getKnownWorldNames().stream()
                .filter(worldName -> worldName.equalsIgnoreCase(requestedWorldName))
                .findFirst();
    }

    static String path(World world, ProtectionKey key) {
        return path(world.getName(), key);
    }

    static String path(String worldName, ProtectionKey key) {
        return ConfigSchema.path(worldName, key);
    }

    private FileConfiguration config() {
        return configSupplier.get();
    }

    private void rebuildCache(FileConfiguration config) {
        allowedByWorld.clear();
        for (String worldName : ConfigSchema.configuredWorldNames(config)) {
            cacheWorld(config, worldName);
        }
    }

    private void cacheWorld(FileConfiguration config, String worldName) {
        EnumMap<ProtectionKey, Boolean> worldSettings = new EnumMap<>(ProtectionKey.class);
        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            worldSettings.put(key, config.getBoolean(path(worldName, key), true));
        }
        allowedByWorld.put(worldName, worldSettings);
    }
}
