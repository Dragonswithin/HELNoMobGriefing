package io.github.dragonswithin.nomobgriefing;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Paper entry point for the HEL-NoMobGriefing plugin (descriptor name in {@code plugin.yml}; Paper keeps
 * its data in {@code plugins/HEL-NoMobGriefing/}).
 *
 * <p>On enable it saves the bundled {@code config.yml} if absent, creates the shared {@link GriefingConfig}
 * and has it upgrade the config through {@link ConfigSchema} with defaults for loaded worlds, registers
 * {@link NoMobGriefingListener}, and binds {@link NoMobGriefingCommand} to the {@code nmg} command. A
 * missing {@code nmg} command entry disables the plugin. On disable it saves the current config.
 */
public final class NoMobGriefing extends JavaPlugin {
    private GriefingConfig griefingConfig;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        griefingConfig = new GriefingConfig(this);
        griefingConfig.addDefaultsForLoadedWorlds();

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
    }

    @Override
    public void onDisable() {
        saveConfig();
    }
}
