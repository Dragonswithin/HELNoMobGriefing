package io.github.dragonswithin.nomobgriefing;

import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Holds the rules of every world while the plugin runs and decides whether a {@link ProtectionKey} is
 * allowed in a world. {@link NoMobGriefingListener}, {@code /nmg} in {@link NoMobGriefingCommand} and the
 * AI tools in {@code tools.GriefingTools} all ask this one owner, so they cannot disagree.
 *
 * <p>The settings in force come from the server's {@code config.yml} at the start and change only through this class: when
 * a world without settings loads or is named in a command, and when a rule is set. Decisions come from a cache of them,
 * because every griefing event needs one. A world or rule without a value is allowed. {@link ConfigSchema} owns the layout
 * and the defaults.
 *
 * <p>Each change is made twice, in the settings in force and in the file as it is then. So whatever the server's owner
 * edits there meanwhile stays, and counts from the next start. {@link ConfigFile} does that and says why when a change
 * cannot be saved. It is in force all the same, until the server stops.
 *
 * <p>The AI tools can call the public methods only. One of these changes a setting,
 * {@link #setAllowed(String, ProtectionKey, boolean)}; the others read and leave settings and file as they
 * are. Everything runs on the server thread.
 */
public final class GriefingConfig {
    private final ConfigFile file;
    private final Supplier<List<String>> loadedWorldNames;
    private final Logger log;
    private final FileConfiguration config;
    private final Map<String, EnumMap<ProtectionKey, Boolean>> allowedByWorld = new LinkedHashMap<>();

    /** Takes the settings from the file and adds what the loaded worlds lack, there too. */
    GriefingConfig(ConfigFile file, Supplier<List<String>> loadedWorldNames, Logger log) {
        this.file = file;
        this.loadedWorldNames = loadedWorldNames;
        this.log = log;
        this.config = file.start(settings -> ConfigSchema.upgrade(settings, loadedWorldNames.get()));
        ConfigSchema.configuredWorldNames(config).forEach(this::cacheWorld);
    }

    void addDefaultsForWorld(World world) {
        addDefaultsForWorld(world.getName());
    }

    /** Gives a world the default of every rule that it has no value for. The log says when they cannot be saved. */
    void addDefaultsForWorld(String worldName) {
        boolean added = ConfigSchema.ensureWorld(config, worldName);
        cacheWorld(worldName);
        if (added) {
            file.save(config, saved -> ConfigSchema.ensureWorld(settled(saved), worldName)).ifPresent(problem -> log.warning(
                    "The default rules of the world " + worldName + " are in force until the server stops and are not saved, "
                            + "because " + problem + ". The next start adds them, once that is repaired."));
        }
    }

    boolean isAllowed(World world, ProtectionKey key) {
        return isAllowed(world.getName(), key);
    }

    /**
     * Whether the griefing that a rule covers may happen in a world.
     *
     * @param worldName the exact world name
     * @param key the rule
     * @return false only when the world's settings block it
     */
    public boolean isAllowed(String worldName, ProtectionKey key) {
        EnumMap<ProtectionKey, Boolean> worldSettings = allowedByWorld.get(worldName);
        if (worldSettings == null) {
            return true;
        }
        return worldSettings.getOrDefault(key, true);
    }

    /**
     * Whether the settings in force name a world. A world without settings allows every rule.
     *
     * @param worldName the exact world name
     * @return whether the rules of this world come from its settings
     */
    public boolean isConfigured(String worldName) {
        return allowedByWorld.containsKey(worldName) && config.isSet(ConfigSchema.worldPath(worldName));
    }

    /**
     * Whether the settings in force say true or false for a rule in a world. Otherwise
     * {@link #isAllowed(String, ProtectionKey)} answers with its default, allowed.
     *
     * @param worldName the exact world name
     * @param key the rule
     * @return whether the answer comes from the settings
     */
    public boolean isConfigured(String worldName, ProtectionKey key) {
        return allowedByWorld.containsKey(worldName)
                && config.get(ConfigSchema.path(worldName, key), null) instanceof Boolean;
    }

    /**
     * The version of the settings.
     *
     * @return the whole number at {@code config-version}, which every start brings up to date
     */
    public int getConfigVersion() {
        return ConfigSchema.version(config);
    }

    /** What {@code ai-tools.access} said when the plugin started; see {@link ConfigSchema#aiToolsAccess}. */
    Object getAiToolsAccess() {
        return ConfigSchema.aiToolsAccess(config);
    }

    /**
     * Allows or blocks the griefing of a rule in a world, at once, and saves that. In {@code config.yml} nothing but this
     * rule changes, so an edit that somebody made there stays, except one of the same rule.
     *
     * @param worldName the exact world name
     * @param key the rule
     * @param allowed true to allow the griefing that the rule covers, false to block it
     * @return why the change is not saved and counts only until the server stops, or empty when it is saved
     */
    public Optional<String> setAllowed(String worldName, ProtectionKey key, boolean allowed) {
        addDefaultsForWorld(worldName);
        ConfigSchema.setRule(config, worldName, key, allowed);
        cacheWorld(worldName);
        return file.save(config, saved -> ConfigSchema.setRule(settled(saved), worldName, key, allowed));
    }

    /**
     * What {@code config.yml} says for a rule now, which counts from the next start. It is another answer than
     * {@link #isAllowed(String, ProtectionKey)} when somebody edited the file or when a change could not be saved.
     *
     * @param worldName the exact world name
     * @param key the rule
     * @return true or false, or empty when the file says neither for this rule
     * @throws IOException when the file cannot be read, is no valid YAML or holds a name twice; the message names the fault
     *         for the owner
     */
    public Optional<Boolean> readSaved(String worldName, ProtectionKey key) throws IOException {
        return file.read().map(saved ->
                settled(saved).get(ConfigSchema.path(worldName, key), null) instanceof Boolean allowed ? allowed : null);
    }

    /** What the next start makes of the names with dots in the file as it is now. */
    private FileConfiguration settled(FileConfiguration saved) {
        DottedNames.settle(saved, loadedWorldNames.get());
        return saved;
    }

    /**
     * The worlds that are loaded now, in the server's order.
     *
     * @return their names
     */
    public List<String> getLoadedWorldNames() {
        return List.copyOf(loadedWorldNames.get());
    }

    /**
     * The worlds that a command or an AI tool can name: the loaded ones, then those with settings only.
     *
     * @return their names, without repeats
     */
    public List<String> getKnownWorldNames() {
        Set<String> names = new LinkedHashSet<>();
        names.addAll(loadedWorldNames.get());
        names.addAll(allowedByWorld.keySet());
        return List.copyOf(names);
    }

    /**
     * Finds a world by name, ignoring case.
     *
     * @param requestedWorldName the name as typed
     * @return the exact name, or empty when the world is neither loaded nor has settings
     */
    public Optional<String> findKnownWorldName(String requestedWorldName) {
        return getKnownWorldNames().stream()
                .filter(worldName -> worldName.equalsIgnoreCase(requestedWorldName))
                .findFirst();
    }

    /**
     * Where the settings file holds a rule of a world, for a text that a person reads.
     *
     * @param worldName the exact world name
     * @param key the rule
     * @return the names on the way to it, such as {@code worlds.world.creeper}
     */
    public static String path(String worldName, ProtectionKey key) {
        return String.join(".", ConfigSchema.WORLDS_PATH, worldName, key.configKey());
    }

    private void cacheWorld(String worldName) {
        EnumMap<ProtectionKey, Boolean> worldSettings = new EnumMap<>(ProtectionKey.class);
        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            worldSettings.put(key, config.getBoolean(ConfigSchema.path(worldName, key), true));
        }
        allowedByWorld.put(worldName, worldSettings);
    }
}
