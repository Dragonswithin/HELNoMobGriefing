package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Proves that {@link ConfigFile} loses nothing of the owner's {@code config.yml}: a damaged file is kept under another
 * name or left alone, and one with a name twice, or one that cannot be written, stays as it was. It also proves what the
 * log and {@code /nmg} say then, and what a new server gets. The server is that of {@link GriefingConfigFixture}. What
 * becomes of an edit while the server runs is proved in {@link GriefingConfigTest}.
 *
 * <p>Not proved here is the save into a file that belongs to another account or is mounted by itself, because a test cannot
 * make one.
 */
class ConfigFileTest {
    private static final String VALID = """
            config-version: 3
            worlds:
              world:
                creeper: true
                sheep: false
              Museum:
                tnt: false
            """;
    /** A tab before the word sheep, in line 5. */
    private static final String TAB = VALID.replace("    sheep", "\tsheep");
    private static final String FAULT_OF_TAB = "config.yml cannot be read: line 5: found character '\\t(TAB)' that cannot "
            + "start any token. (Do not use \\t(TAB) for indentation)";

    @TempDir
    private Path folder;

    @ParameterizedTest
    @MethodSource("damagedFiles")
    void aDamagedFileIsKeptUnderAnotherNameAndTheDefaultsCount(String damaged, String fault) throws IOException {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, damaged, "world", "Garden");

        assertEquals(List.of("config-damaged-1.yml", "config.yml"), names());
        assertEquals(damaged, Files.readString(folder.resolve("config-damaged-1.yml")));
        assertDefaultsAreInForce(server);
        assertEquals(1, server.log().size(), server.log()::toString);
        String line = server.log().getFirst();
        assertTrue(line.startsWith("WARNING config.yml cannot be read: " + fault), line);
        assertTrue(line.endsWith(". It is kept unchanged as " + folder.resolve("config-damaged-1.yml") + ", and the default "
                + "rules are in force. To get your rules back, repair that file, put it back as "
                + folder.resolve("config.yml") + " and restart the server."), line);

        List<String> inForce = server.inForce();
        String written = server.disk();
        server.restart();
        assertEquals(inForce, server.inForce());
        assertEquals(written, server.disk());
        assertEquals(List.of(), server.log());
    }

    private static Stream<Arguments> damagedFiles() {
        return Stream.of(
                Arguments.of(TAB, "line 5: found character '\\t(TAB)' that cannot start any token."),
                Arguments.of(VALID.replace("creeper: true", "creeper: \"true"),
                        "line 8: found unexpected end of stream, while scanning a quoted scalar that begins in line 4"),
                Arguments.of(VALID.replace("sheep: false", "sheep false"),
                        "line 6: could not find expected ':', while scanning a simple key that begins in line 5"),
                Arguments.of("just words\n", "it holds no valid settings (Top level is not a Map.)"),
                Arguments.of("- a list\n", "it holds no valid settings (Top level is not a Map.)"),
                Arguments.of(VALID + "note: !unknown words\n", "line 8: could not determine a constructor for the tag !unknown"),
                Arguments.of(VALID + "note: !!int words\n", "it holds no valid settings (For input string: \"words\""),
                Arguments.of(VALID.replace("Museum", "Mus\0um"), "line 6: YAML does not allow the character U+0000"),
                Arguments.of("\0".repeat(3000), "line 1: YAML does not allow the character U+0000"),
                Arguments.of("# " + "long\n# ".repeat(900) + "\u0007\n" + VALID,
                        "line 901: YAML does not allow the character U+0007")
        );
    }

    @Test
    void aFileThatNobodyMayReadIsKeptToo() throws IOException {
        Path file = Files.writeString(folder.resolve("config.yml"), VALID);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("-w-------"));
        assumeFalse(Files.isReadable(file), "This account may read everything.");

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(folder, "world", "Garden");

        assertDefaultsAreInForce(server);
        assertTrue(server.log().getFirst().startsWith("WARNING config.yml cannot be read: access denied. It is kept"),
                server.log()::toString);
        Path kept = folder.resolve("config-damaged-1.yml");
        assertEquals("-w-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(kept)));
        Files.setPosixFilePermissions(kept, PosixFilePermissions.fromString("rw-------"));
        assertEquals(VALID, Files.readString(kept));

        String saved = server.disk();
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("-w-------"));
        assertTrue(server.nmg("tnt", "disable", "world").getLast().contains("because config.yml cannot be read: access denied."));
        assertEquals("-w-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        assertEquals(saved, server.disk());
    }

    @Test
    void aFolderWithTheNameOfTheFileIsKeptToo() throws IOException {
        Files.writeString(Files.createDirectories(folder.resolve("config.yml")).resolve("mine.yml"), VALID);

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(folder, "world", "Garden");

        assertDefaultsAreInForce(server);
        assertEquals(VALID, Files.readString(folder.resolve("config-damaged-1.yml/mine.yml")));
    }

    @Test
    void anEarlierDamagedFileKeepsItsName() throws IOException {
        Files.writeString(folder.resolve("config-damaged-1.yml"), "the first");
        Files.createSymbolicLink(folder.resolve("config-damaged-2.yml"), Path.of("a link to nothing"));

        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, TAB, "world", "Garden");

        assertEquals("the first", Files.readString(folder.resolve("config-damaged-1.yml")));
        assertTrue(Files.isSymbolicLink(folder.resolve("config-damaged-2.yml")));
        assertEquals(TAB, Files.readString(folder.resolve("config-damaged-3.yml")));
        assertTrue(server.log().getFirst().contains("config-damaged-3.yml"), server.log()::toString);
    }

    @Test
    void aDamagedFileThatCannotBeRenamedStaysAndNothingIsWritten() throws IOException {
        Files.writeString(folder.resolve("config.yml"), TAB);
        GriefingConfigFixture server;
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-xr-x---"));
        try {
            assumeFalse(Files.isWritable(folder), "This account may write everywhere.");
            server = GriefingConfigFixture.startedAsItIs(folder, "world", "Garden");
        } finally {
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwxr-x---"));
        }

        assertDefaultsAreInForce(server);
        assertEquals(List.of("WARNING " + FAULT_OF_TAB + ". It could not be renamed either: access denied. So "
                + folder.resolve("config.yml") + " stays as it is, and the default rules are in force without being saved. "
                + "Repair the file and restart the server."), server.log());
        server.nmg("creeper", "enable", "world");
        server.loadWorld("Later");
        assertEquals(TAB, server.disk());
        assertEquals(List.of("config.yml"), names());

        server.write(VALID);
        assertEquals(List.of("sheep is now enabled in world."), server.nmg("sheep", "enable", "world"));
        assertEquals(VALID.replace("sheep: false", "sheep: true"), server.disk());
    }

    /** The plugin cannot even see whether there is a file. */
    @Test
    void aFolderThatNobodyMayEnterIsNotTakenForThatOfANewServer() throws IOException {
        Path closed = Files.createDirectories(folder.resolve("closed"));
        Path file = Files.writeString(closed.resolve("config.yml"), VALID);
        GriefingConfigFixture server;
        Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
        try {
            assumeFalse(Files.isReadable(file), "This account may read everything.");
            server = GriefingConfigFixture.startedAsItIs(closed, "world", "Garden");
        } finally {
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
        }

        assertDefaultsAreInForce(server);
        assertEquals(List.of("WARNING config.yml cannot be read: access denied. It could not be renamed either: access denied. "
                + "So " + file + " stays as it is, and the default rules are in force without being saved. Repair the file and "
                + "restart the server."), server.log());
        assertEquals(VALID, server.disk());
    }

    /** Bukkit takes the last one without a word, and its save drops the first. */
    @ParameterizedTest
    @MethodSource("filesWithANameTwice")
    void aFileWithANameTwiceIsNotWrittenAndTheLastOneCounts(String twice, String fault, boolean sheep) throws IOException {
        String problem = "config.yml holds a name twice (" + fault + "), and a save would drop the first one";

        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, twice, "world");

        assertEquals(List.of("WARNING " + problem + ". So the plugin does not write into the file, and only the last one "
                + "counts. Repair the file and restart the server."), server.log());
        assertEquals(sheep, server.config().isAllowed("world", ProtectionKey.SHEEP));
        assertFalse(server.config().isAllowed("Museum", ProtectionKey.TNT));
        assertFalse(server.config().isAllowed("world", ProtectionKey.DOOR));
        assertEquals(List.of("wither is now enabled in world.", "This counts until the server stops and is not saved, because "
                + problem + ". Give the command again once that is repaired."), server.nmg("wither", "enable", "world"));
        server.loadWorld("Later");
        assertEquals(twice, server.disk());
        assertEquals(List.of("config.yml"), names());

        server.write(VALID);
        assertEquals(List.of("sheep is now enabled in world."), server.nmg("sheep", "enable", "world"));
        assertEquals(VALID.replace("sheep: false", "sheep: true"), server.disk());
    }

    private static Stream<Arguments> filesWithANameTwice() {
        return Stream.of(
                Arguments.of(VALID + "worlds:\n  Museum:\n    tnt: false\n", "line 8: found duplicate key worlds", true),
                Arguments.of(VALID.replace("    sheep: false\n", "    sheep: false\n    sheep: true\n"),
                        "line 6: found duplicate key sheep", true),
                Arguments.of(VALID + "mine:\n  - {note: one, note: two}\n", "line 9: found duplicate key note", false)
        );
    }

    /** A folder with something in it stands where the new text would be written first, so the disk refuses the save. */
    @Test
    void aSaveThatBreaksOffLeavesTheOldFile() throws IOException {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, VALID, "world");
        String saved = server.disk();
        Files.createDirectories(folder.resolve("config.yml.tmp/in the way"));

        List<String> answer = server.nmg("creeper", "disable", "world");

        assertEquals(List.of("creeper is now disabled in world.", "This counts until the server stops and is not saved, "
                + "because config.yml cannot be written: DirectoryNotEmptyException. Give the command again once that is "
                + "repaired."), answer);
        assertFalse(server.config().isAllowed("world", ProtectionKey.CREEPER));
        assertEquals(saved, server.disk());
    }

    @Test
    void aWriteProtectedFileStaysAsItIsAndItsRulesCount() throws IOException {
        Path file = Files.writeString(folder.resolve("config.yml"), VALID);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r-----"));
        assumeFalse(Files.isWritable(file), "This account may write everything.");

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(folder, "world");

        assertEquals(List.of("WARNING config.yml cannot be written: it is write-protected. The rules are in force all the same. "
                + "What this start added to them is not saved."), server.log());
        assertFalse(server.config().isAllowed("world", ProtectionKey.SHEEP));
        assertFalse(server.config().isAllowed("world", ProtectionKey.DOOR));
        assertTrue(server.nmg("sheep", "enable", "world").getLast().contains("it is write-protected"));
        assertEquals(VALID, server.disk());
        assertEquals(List.of("config.yml"), names());
    }

    @Test
    void aSaveReplacesTheFileAndKeepsItsPermissionsAndALinkToIt() throws IOException {
        Path elsewhere = Files.createDirectories(folder.resolve("elsewhere"));
        Path shared = Files.writeString(elsewhere.resolve("rules.yml"), VALID);
        // No new file gets these by itself, because every usual umask takes some of them away.
        Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rw-rw-rw-"));
        Path plugin = Files.createDirectories(folder.resolve("plugin"));
        Files.createSymbolicLink(plugin.resolve("config.yml"), Path.of("../elsewhere/rules.yml"));

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(plugin, "world");
        Object old = Files.readAttributes(shared, BasicFileAttributes.class).fileKey();
        server.nmg("creeper", "disable", "world");

        assertTrue(Files.isSymbolicLink(plugin.resolve("config.yml")));
        assertTrue(Files.readString(shared).contains("    creeper: false "));
        assertNotEquals(old, Files.readAttributes(shared, BasicFileAttributes.class).fileKey());
        assertEquals("rw-rw-rw-", PosixFilePermissions.toString(Files.getPosixFilePermissions(shared)));
        try (Stream<Path> files = Files.list(elsewhere)) {
            assertEquals(List.of(shared), files.toList());
        }
    }

    @Test
    void aNewServerGetsTheBundledFile() throws IOException {
        Path newFolder = folder.resolve("plugins/HEL-NoMobGriefing");

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(newFolder, "world");

        assertEquals(List.of(), server.log());
        assertEquals(GriefingConfigFixture.bundledFile().replace("\"off\"", "'off'").stripTrailing(),
                withoutTheCommentsOfTheWorlds(server.disk()));
        server.restart();
        assertEquals(List.of(), server.log());
    }

    @Test
    void aFileThatIsGoneIsWrittenFromTheRulesInForce() throws IOException {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, VALID, "world");
        Files.delete(folder.resolve("config.yml"));

        assertEquals(1, server.nmg("creeper", "disable", "world").size());

        List<String> inForce = server.inForce();
        server.restart();
        assertEquals(inForce, server.inForce());
        assertFalse(server.config().isAllowed("Museum", ProtectionKey.TNT));
    }

    /** Bukkit reads such a file too. The byte is an umlaut in the encoding that old editors on Windows used. */
    @Test
    void aCommentInAnotherEncodingIsNoDamage() throws IOException {
        byte[] old = ("# f\u00fcr alle\n" + VALID).getBytes(StandardCharsets.ISO_8859_1);
        Files.write(folder.resolve("config.yml"), old);

        GriefingConfigFixture server = GriefingConfigFixture.startedAsItIs(folder, "world");

        assertFalse(server.config().isAllowed("world", ProtectionKey.SHEEP));
        assertEquals(List.of("config.yml"), names());
    }

    /** The rules of the bundled file, and those of a loaded world that it does not name. */
    private static void assertDefaultsAreInForce(GriefingConfigFixture server) {
        assertEquals(List.of("creeper", "door", "enderdragon", "enderman", "ghast", "wither"), blockedIn(server, "world"));
        assertEquals(List.of(), blockedIn(server, "Garden"));
        assertTrue(server.config().isConfigured("Garden"));
        assertFalse(server.config().isConfigured("Museum"));
    }

    private static List<String> blockedIn(GriefingConfigFixture server, String world) {
        return Stream.of(ProtectionKey.values())
                .filter(rule -> !server.config().isAllowed(world, rule))
                .map(ProtectionKey::configKey)
                .sorted()
                .toList();
    }

    /** The bundled file does without a comment above each world and behind each rule. */
    private static String withoutTheCommentsOfTheWorlds(String text) {
        return text.replaceAll("(?m)^  # Settings for world '.*'\\.\n", "")
                .replaceAll("(?m)^(    [a-z_]+: (true|false)) # .*$", "$1")
                .stripTrailing();
    }

    private List<String> names() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }
}
