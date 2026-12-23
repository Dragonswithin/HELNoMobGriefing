package io.github.dragonswithin.nomobgriefing;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * The settings of a running server, for tests: a real {@link GriefingConfig} over a real {@code config.yml} in a folder
 * of the test. The test writes that file as its owner does with an editor, runs {@code /nmg}, loads worlds, restarts the
 * plugin, and reads the file and the log.
 *
 * <p>A restart only starts again, because the plugin does nothing to the file when it stops. That is proved in
 * {@link NoMobGriefingTest}.
 *
 * <p>Public for the tests of the AI tools: they are in another package, from which the constructor of
 * {@link GriefingConfig} and what only the plugin itself calls are hidden on purpose.
 */
public final class GriefingConfigFixture {
    private static final String PREFIX = "[HEL-NoMobGriefing] ";

    private final Path file;
    private final List<String> loadedWorlds;
    private final List<String> log = new ArrayList<>();
    private GriefingConfig config;

    private GriefingConfigFixture(Path folder, String... loadedWorlds) {
        this.file = folder.resolve("config.yml");
        this.loadedWorlds = new ArrayList<>(List.of(loadedWorlds));
    }

    /** Starts the plugin's settings on a server whose {@code config.yml} holds this text, with these loaded worlds. */
    public static GriefingConfigFixture startedIn(Path folder, String text, String... loadedWorlds) {
        GriefingConfigFixture server = new GriefingConfigFixture(folder, loadedWorlds);
        server.write(text);
        server.restart();
        return server;
    }

    /** The same with whatever is in the folder now, which is nothing on a new server. */
    public static GriefingConfigFixture startedAsItIs(Path folder, String... loadedWorlds) {
        GriefingConfigFixture server = new GriefingConfigFixture(folder, loadedWorlds);
        server.restart();
        return server;
    }

    /** Starts the plugin again with the file that is on disk now, and with an empty log. */
    public void restart() {
        log.clear();
        Logger logger = new Logger(null, null) {
            @Override
            public void log(LogRecord entry) {
                log.add(entry.getLevel() + " " + entry.getMessage());
            }
        };
        ConfigFile configFile =
                new ConfigFile(file, () -> YamlConfiguration.loadConfiguration(new StringReader(bundledFile())), logger);
        config = new GriefingConfig(configFile, () -> loadedWorlds, logger);
    }

    /** A server's file with this text, as {@link ConfigFile} reads it. */
    static YamlConfiguration loadedAsOnServer(String text) {
        return loaded(text, ConfigSchema.SEPARATOR);
    }

    /** The same for a test that looks into the file. As usual in Bukkit, a path has dots: {@code worlds.world.creeper}. */
    static YamlConfiguration loaded(String text) {
        return loaded(text, '.');
    }

    private static YamlConfiguration loaded(String text, char separator) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().pathSeparator(separator);
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException invalid) {
            throw new IllegalArgumentException(text, invalid);
        }
        return yaml;
    }

    /** The {@code config.yml} that a new server gets. */
    static String bundledFile() {
        try (InputStream file = NoMobGriefing.class.getResourceAsStream("/config.yml")) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    public GriefingConfig config() {
        return config;
    }

    /** What the plugin decides now for every rule in every world, such as {@code world creeper false}. */
    public List<String> inForce() {
        return config.getKnownWorldNames().stream()
                .flatMap(world -> Arrays.stream(ProtectionKey.values())
                        .map(rule -> world + " " + rule.configKey() + " " + config.isAllowed(world, rule)))
                .toList();
    }

    /** What the log has got since the last start, each line after its level. */
    public List<String> log() {
        return log;
    }

    /** What {@code config.yml} on disk holds. */
    public String disk() {
        return read(file);
    }

    static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /** Writes the file on disk as its owner does with an editor. The plugin does not notice. */
    public void write(String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    /** Replaces one place of the file on disk in the same way. */
    public void edit(String written, String edited) {
        String text = disk();
        if (text.indexOf(written) < 0 || text.indexOf(written) != text.lastIndexOf(written)) {
            throw new IllegalArgumentException("Not exactly once in the file: " + written);
        }
        write(text.replace(written, edited));
    }

    /** Adds a world that the server has and has not told plugins about yet, so it has no settings. */
    public void createWorld(String name) {
        loadedWorlds.add(name);
    }

    /** Loads a world as the listener hears of it. */
    public void loadWorld(String name) {
        createWorld(name);
        config.addDefaultsForWorld(name);
    }

    public void unloadWorld(String name) {
        loadedWorlds.remove(name);
    }

    /** Runs the plugin's own {@code /nmg} as the console and returns the lines that it answers, without their prefix. */
    public List<String> nmg(String... arguments) {
        List<String> lines = new ArrayList<>();
        new NoMobGriefingCommand(config).onCommand(console(lines), null, "nmg", arguments);
        return lines;
    }

    /** A console that writes the plugin's lines down here, without their prefix. */
    static ConsoleCommandSender console(List<String> lines) {
        return (ConsoleCommandSender) Proxy.newProxyInstance(
                ConsoleCommandSender.class.getClassLoader(),
                new Class<?>[] {ConsoleCommandSender.class},
                (proxy, method, given) -> {
                    if (method.getName().equals("sendMessage") && given[0] instanceof Component message) {
                        lines.add(PlainTextComponentSerializer.plainText().serialize(message).replace(PREFIX, ""));
                    }
                    return null;
                }
        );
    }
}
