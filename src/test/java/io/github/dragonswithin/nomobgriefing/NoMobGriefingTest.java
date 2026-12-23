package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dragonswithin.nomobgriefing.tools.ToolSocket;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Proves that the plugin object itself, enabled and disabled as a server does it, loses nothing of the owner's
 * {@code config.yml}. The server around it has one world and the {@code nmg} command, and no events or scheduler.
 *
 * <p>Also proves the start of the AI tools in {@link NoMobGriefing#openAiTools}: off unless the owner's file says
 * {@code read} or {@code full}, no more than that word allows, and never an exception, because one would turn griefing
 * protection off.
 */
class NoMobGriefingTest {
    private static final String BEFORE_THE_AI_TOOLS = """
            config-version: 3
            worlds:
              world:
                creeper: false
            """;
    private static final String SET_RULE =
            "\"operation\":\"set_rule\",\"input\":{\"rule\":\"creeper\",\"world\":\"world\",\"allowed\":true}}";

    @TempDir
    private Path folder;
    private final List<LogRecord> log = new ArrayList<>();
    private final Logger logger = new Logger(null, null) {
        @Override
        public void log(LogRecord entry) {
            log.add(entry);
        }
    };
    private GriefingConfigFixture server;

    /** One edit before a command and one after it, which leaves the file in a layout that no save would write. */
    @Test
    void editsWhileTheServerRunsSurviveTheStopAndCountAfterIt() throws Exception {
        Path file = folder.resolve("config.yml");
        NoMobGriefing plugin = plugin();
        plugin.setEnabled(true);
        assertTrue(nmg(plugin, "list", "world").containsAll(List.of("creeper: disabled", "blaze: enabled", "tnt: enabled")));

        Files.writeString(file, Files.readString(file).replaceFirst("(  world:\n    blaze: )true", "$1false"));
        assertEquals(List.of("tnt is now disabled in world."), nmg(plugin, "tnt", "disable", "world"));
        String edited = Files.readString(file)
                .replaceFirst("(  world:\n    blaze: .*\n)    creeper: false", "$1\n    creeper:   true");
        Files.writeString(file, edited);
        assertTrue(nmg(plugin, "list", "world").containsAll(List.of("creeper: disabled", "blaze: enabled", "tnt: disabled")));
        plugin.setEnabled(false);
        assertEquals(edited, Files.readString(file));

        plugin = plugin();
        plugin.setEnabled(true);
        assertTrue(nmg(plugin, "list", "world").containsAll(List.of("creeper: enabled", "blaze: disabled", "tnt: disabled")));
        plugin.setEnabled(false);
        assertEquals(edited, Files.readString(file));
    }

    @Test
    void aDamagedFileIsKeptWhenThePluginStarts() throws Exception {
        String damaged = BEFORE_THE_AI_TOOLS + "\tMuseum:\n";
        Files.writeString(folder.resolve("config.yml"), damaged);

        NoMobGriefing plugin = plugin();
        plugin.setEnabled(true);
        plugin.setEnabled(false);

        assertEquals(damaged, Files.readString(folder.resolve("config-damaged-1.yml")));
        assertTrue(Files.readString(folder.resolve("config.yml")).startsWith("# HEL-NoMobGriefing configuration\n"));
        assertEquals(Level.WARNING, log.getFirst().getLevel());
        assertTrue(log.getFirst().getMessage().contains("line 5"), log.getFirst()::getMessage);
    }

    /**
     * The plugin as a server has it before the start. Only a server can construct and initialize a {@code JavaPlugin}, so
     * this object has not been through a constructor, and what the plugin gets from that class is set field by field.
     */
    private NoMobGriefing plugin() throws Exception {
        Class<?> factory = Class.forName("sun.reflect.ReflectionFactory");
        Constructor<?> withoutConstructor = (Constructor<?>) factory
                .getMethod("newConstructorForSerialization", Class.class, Constructor.class)
                .invoke(factory.getMethod("getReflectionFactory").invoke(null), NoMobGriefing.class,
                        Object.class.getDeclaredConstructor());
        NoMobGriefing plugin = (NoMobGriefing) withoutConstructor.newInstance();
        Constructor<PluginCommand> command = PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
        command.setAccessible(true);
        Server server = answering(Server.class, Map.of(
                "getWorlds", List.of(answering(World.class, Map.of("getName", "world"))),
                "getPluginManager", answering(PluginManager.class, Map.of()),
                "getPluginCommand", command.newInstance("nmg", plugin)
        ));
        try (InputStream descriptor = NoMobGriefing.class.getResourceAsStream("/plugin.yml")) {
            PluginDescriptionFile description = new PluginDescriptionFile(descriptor);
            Map<String, Object> fields = Map.of("server", server, "description", description, "pluginMeta", description,
                    "dataFolder", folder.toFile(), "configFile", folder.resolve("config.yml").toFile(),
                    "classLoader", NoMobGriefing.class.getClassLoader(), "logger", logger);
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                Field field = JavaPlugin.class.getDeclaredField(entry.getKey());
                field.setAccessible(true);
                field.set(plugin, entry.getValue());
            }
        }
        return plugin;
    }

    /** An object that gives these answers by method name, and null to everything else. */
    private static <T> T answering(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, given) -> answers.get(method.getName())));
    }

    private static List<String> nmg(NoMobGriefing plugin, String... arguments) {
        List<String> lines = new ArrayList<>();
        plugin.getCommand("nmg").execute(GriefingConfigFixture.console(lines), "nmg", arguments);
        return lines;
    }

    @ParameterizedTest
    @CsvSource({
            "'', INFO",
            "'ai-tools:\n  access: off\n', INFO",
            "'ai-tools:\n  access: \"off\"\n', INFO",
            "'ai-tools: full\n', INFO",
            "'ai-tools:\n  access: everything\n', WARNING",
            "'ai-tools:\n  access: true\n', WARNING"
    })
    void withoutAClearWordThereIsNoSocketAndTheLogSaysWhy(String setting, String level) {
        assertNull(open(setting));

        assertFalse(Files.exists(socket()));
        assertEquals(level, log.getFirst().getLevel().getName());
        assertTrue(log.getFirst().getMessage().contains("ai-tools.access"));
        assertTrue(log.getLast().getMessage().startsWith("AI tools are off"));
    }

    @Test
    void withReadAccessItAnswersAndRefusesAChange() throws Exception {
        try (ToolSocket _ = open("ai-tools:\n  access: read\n")) {
            String answer = ask("{\"op\":\"call\",\"operation\":\"explain\","
                    + "\"input\":{\"rule\":\"creeper\",\"world\":\"world\"}}");
            assertTrue(answer.startsWith("{\"ok\":true"), answer);
            assertTrue(answer.contains("\"state\":\"blocked\",\"source\":\"configured\""), answer);

            String refused = ask("{\"op\":\"call\"," + SET_RULE);
            assertTrue(refused.contains("\"code\":\"forbidden\""), refused);
        }
        assertFalse(Files.exists(socket()));
        assertEquals(List.of("AI tools are on with read access."), log.stream().map(LogRecord::getMessage).toList());
    }

    @Test
    void withFullAccessItMakesAPlannedChange() throws Exception {
        try (ToolSocket _ = open("ai-tools:\n  access: full\n")) {
            String planned = ask("{\"op\":\"call\"," + SET_RULE);
            assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));

            String plan = planned.replaceFirst(".*\"plan\":\"([0-9a-f]+)\".*\\s*", "$1");
            String made = ask("{\"op\":\"apply\",\"plan\":\"" + plan + "\"," + SET_RULE);

            assertTrue(made.startsWith("{\"ok\":true"), made);
            assertTrue(server.config().isAllowed("world", ProtectionKey.CREEPER));
            assertTrue(server.disk().contains("    creeper: true "));
        }
        assertEquals("AI tools are on with full access.", log.getFirst().getMessage());
        assertTrue(log.getLast().getMessage().startsWith("An AI assistant changed something: set_rule"));
    }

    @Test
    void aSocketThatCannotOpenIsOnlyAWarning() throws Exception {
        Files.writeString(socket(), "someone's file");

        assertNull(open("ai-tools:\n  access: full\n"));

        assertEquals("someone's file", Files.readString(socket()));
        assertEquals(1, log.size());
        assertEquals(Level.WARNING, log.getFirst().getLevel());
    }

    /** Starts on a file with this text for the AI tools after the settings of an earlier version. */
    private ToolSocket open(String setting) {
        server = GriefingConfigFixture.startedIn(folder, BEFORE_THE_AI_TOOLS + setting, "world");
        return NoMobGriefing.openAiTools(server.config(), "1.2.3-test", folder, Runnable::run, logger);
    }

    private String ask(String request) throws IOException {
        try (SocketChannel channel = SocketChannel.open(UnixDomainSocketAddress.of(socket()))) {
            channel.write(StandardCharsets.UTF_8.encode(request + "\n"));
            return new String(Channels.newInputStream(channel).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Path socket() {
        return folder.resolve(ToolSocket.FILE_NAME);
    }
}
