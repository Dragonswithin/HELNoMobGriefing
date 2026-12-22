package io.github.dragonswithin.nomobgriefing;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * The settings of a running server, for tests: a real {@link GriefingConfig} over the text of a server's
 * {@code config.yml}, after the upgrade that the plugin does when it starts. Saves are only counted, and nothing is
 * written to disk.
 *
 * <p>The bundled {@code config.yml} is attached as defaults, as {@code JavaPlugin} does. Bukkit then answers
 * some questions from those defaults, so a test without them can pass where a server behaves differently.
 */
final class GriefingConfigFixture {
    private final YamlConfiguration yaml;
    private final GriefingConfig config;
    private int saves;

    private GriefingConfigFixture(String text, List<String> loadedWorlds) {
        this.yaml = loadedAsOnServer(text);
        this.config = new GriefingConfig(() -> yaml, () -> saves++, () -> loadedWorlds);
    }

    /** Starts the plugin's settings on a server with this file and these loaded worlds. */
    static GriefingConfigFixture started(String text, String... loadedWorlds) {
        GriefingConfigFixture server = new GriefingConfigFixture(text, List.of(loadedWorlds));
        server.config.addDefaultsForLoadedWorlds();
        return server;
    }

    /** A server's file as {@code JavaPlugin} loads it, with the bundled file as defaults. */
    static YamlConfiguration loadedAsOnServer(String file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new StringReader(file));
        yaml.setDefaults(YamlConfiguration.loadConfiguration(new StringReader(bundledFile())));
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

    GriefingConfig config() {
        return config;
    }

    /** What the server's file would hold if it were saved now, without the bundled defaults. */
    YamlConfiguration file() {
        return YamlConfiguration.loadConfiguration(new StringReader(yaml.saveToString()));
    }

    int saves() {
        return saves;
    }
}
