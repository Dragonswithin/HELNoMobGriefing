package io.github.dragonswithin.nomobgriefing;

import io.github.dragonswithin.nomobgriefing.tools.GriefingTools;
import io.github.dragonswithin.nomobgriefing.tools.ToolAccess;
import io.github.dragonswithin.nomobgriefing.tools.ToolSocket;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Paper entry point for the HEL-NoMobGriefing plugin (descriptor name in {@code plugin.yml}; Paper keeps
 * its data in {@code plugins/HEL-NoMobGriefing/}).
 *
 * <p>On enable it creates the shared {@link GriefingConfig}, which takes the settings from {@code config.yml}
 * through {@link ConfigFile} and adds defaults for loaded worlds, registers {@link NoMobGriefingListener},
 * and binds {@link NoMobGriefingCommand} to the {@code nmg} command. A missing {@code nmg} command entry
 * disables the plugin. Last, with protection already working, it opens the socket of the AI tools
 * ({@link GriefingTools}) in the data folder as far as {@code ai-tools.access} allows, which is not at all by
 * default; a socket that cannot open is a warning. On disable it closes that socket. It saves nothing then,
 * because every change is saved when it is made, and a save now could only undo what somebody edited in the
 * file while the server ran.
 */
public final class NoMobGriefing extends JavaPlugin {
    private GriefingConfig griefingConfig;
    private ToolSocket aiTools;

    @Override
    public void onEnable() {
        ConfigFile configFile = new ConfigFile(
                getDataFolder().toPath().resolve("config.yml"),
                () -> YamlConfiguration.loadConfiguration(getTextResource("config.yml")),
                getLogger()
        );
        griefingConfig = new GriefingConfig(
                configFile,
                () -> getServer().getWorlds().stream().map(World::getName).toList(),
                getLogger()
        );

        getServer().getPluginManager().registerEvents(new NoMobGriefingListener(griefingConfig), this);

        NoMobGriefingCommand commandHandler = new NoMobGriefingCommand(griefingConfig);
        PluginCommand command = getCommand("nmg");
        if (command == null) {
            getLogger().severe("Command nmg is missing from plugin.yml; disabling HEL-NoMobGriefing.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        command.setExecutor(commandHandler);
        command.setTabCompleter(commandHandler);
        getLogger().info("HEL-NoMobGriefing enabled with " + ProtectionKey.CONFIG_ORDER.size() + " configurable rules.");

        aiTools = openAiTools(
                griefingConfig,
                getPluginMeta().getVersion(),
                getDataFolder().toPath(),
                task -> getServer().getScheduler().runTask(this, task),
                getLogger()
        );
    }

    @Override
    public void onDisable() {
        if (aiTools != null) {
            aiTools.close();
            aiTools = null;
        }
    }

    /**
     * Opens the AI tools, or returns null when the owner has them off or they cannot open. It never throws for
     * that, because an exception while the plugin is enabled would turn griefing protection off. The log says
     * which access holds until the server stops, because the file may say something else by then.
     */
    static ToolSocket openAiTools(
            GriefingConfig config,
            String version,
            Path dataFolder,
            Executor serverThread,
            Logger logger
    ) {
        ToolAccess access = ToolAccess.of(config.getAiToolsAccess(), logger);
        if (access == ToolAccess.OFF) {
            logger.info("AI tools are off, because ai-tools.access in config.yml is neither read nor full.");
            return null;
        }
        try {
            ToolSocket socket = ToolSocket.open(dataFolder, GriefingTools.catalog(config, version, logger), access,
                    serverThread, logger);
            logger.info("AI tools are on with " + access.name().toLowerCase(Locale.ROOT) + " access.");
            return socket;
        } catch (IOException | RuntimeException refused) {
            logger.log(Level.WARNING, "The AI tools could not start. Griefing protection works without them.", refused);
            return null;
        }
    }
}
