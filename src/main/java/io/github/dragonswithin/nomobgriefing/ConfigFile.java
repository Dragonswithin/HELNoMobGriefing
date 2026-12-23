package io.github.dragonswithin.nomobgriefing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.DuplicateKeyException;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.reader.ReaderException;

/**
 * Owns {@code config.yml} on disk. It alone reads and writes that file, and it never drops a setting that the server's
 * owner wrote there. {@link ConfigSchema} decides what belongs in the file, and {@link GriefingConfig} holds the settings
 * that the plugin runs with.
 *
 * <p>The plugin takes its settings from the file once, in {@link #start}. A file that cannot be read or is no valid YAML
 * is renamed to {@code config-damaged-<number>.yml} first, and then the defaults take its place. If it cannot be renamed,
 * the defaults count for that run and nothing is written.
 *
 * <p>What the owner edits while the server runs counts from the next start. {@link #save} therefore never writes the
 * settings in force over a file. It reads the file as it is then, puts one change into it, and does not touch a file that
 * {@link #read} refuses. A new text is complete on the disk before it replaces the old one, so a full disk leaves the old
 * one.
 *
 * <p>A name can stand twice at one place, such as a second {@code worlds}. Bukkit takes the last one without a word, and a
 * save would drop the first. So such a file counts at a start as Bukkit reads it, the log says so, and nothing is written
 * into it.
 *
 * <p>{@code JavaPlugin.getConfig()} and {@code saveConfig()} must stay out of this: to them a damaged file is an empty one,
 * and they write the settings in force over it. Comments and layout survive as far as {@link YamlConfiguration} keeps
 * them. It drops comments inside a list and names without a value, and sets quotes, indents and line breaks its own way.
 *
 * <p>Every method blocks for one small file and belongs on the server thread. A fault of the file is a sentence for the
 * owner, in the log or in the answer. {@link #start} never throws for one, because griefing protection would then be off.
 */
final class ConfigFile {
    private final Path path;
    private final Supplier<FileConfiguration> bundled;
    private final Logger log;

    /**
     * Names the file and leaves it alone.
     *
     * @param path where the server has it
     * @param bundled reads the settings that a new server gets, anew for each call
     * @param log the plugin's logger
     */
    ConfigFile(Path path, Supplier<FileConfiguration> bundled, Logger log) {
        this.path = path;
        this.bundled = bundled;
        this.log = log;
    }

    /**
     * Reads the settings for a run of the plugin, brings them up to date and writes them back if that changed them. A
     * server without the file gets the bundled one. So does a server with a damaged one, which is set aside.
     *
     * @param upgrade adds what is missing and says whether it did
     * @return the settings to run with
     */
    FileConfiguration start(Predicate<FileConfiguration> upgrade) {
        Optional<FileConfiguration> found = Optional.empty();
        boolean writable = true;
        try {
            found = read();
        } catch (NameTwice twice) {
            found = Optional.of(twice.settings);
            writable = false;
            log.warning(twice.getMessage() + ". So the plugin does not write into the file, and only the last one counts. "
                    + "Repair the file and restart the server.");
        } catch (IOException damaged) {
            writable = setAside(damaged.getMessage());
        }
        FileConfiguration settings = found.orElseGet(bundled);
        boolean changed = upgrade.test(settings) || found.isEmpty();
        if (changed && writable) {
            write(settings).ifPresent(problem -> log.warning(problem + ". The rules are in force all the same. What this "
                    + "start added to them is not saved."));
        }
        return settings;
    }

    /**
     * Puts one change of the running plugin into the file as it is now and leaves everything else there as it is. If the
     * file is gone, all settings in force are written.
     *
     * @param inForce the settings that the plugin runs with, which hold the change already
     * @param change makes the change and says whether it had to
     * @return why the file does not hold the change, or empty when it does
     */
    Optional<String> save(FileConfiguration inForce, Predicate<FileConfiguration> change) {
        try {
            FileConfiguration settings = read().orElse(null);
            if (settings == null) {
                return write(inForce);
            }
            return change.test(settings) ? write(settings) : Optional.empty();
        } catch (IOException damaged) {
            return Optional.of(damaged.getMessage());
        }
    }

    /**
     * Reads the file as it is now.
     *
     * @return what it says, or empty when there is no such file
     * @throws IOException when it cannot be read, is no valid YAML or holds a name twice; the message names the fault for
     *         the owner
     */
    Optional<FileConfiguration> read() throws IOException {
        if (Files.notExists(path)) {
            return Optional.empty();
        }
        String text = "";
        YamlConfiguration settings = new YamlConfiguration();
        // Before the text, because Bukkit splits each name in it at once.
        settings.options().pathSeparator(ConfigSchema.SEPARATOR);
        try {
            // Like Bukkit, this takes a byte that is not UTF-8 for an unknown character and not for a fault.
            text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            settings.loadFromString(text);
        } catch (IOException unreadable) {
            throw new IOException("config.yml cannot be read: " + reason(unreadable), unreadable);
        } catch (InvalidConfigurationException | RuntimeException invalid) {
            // Bukkit wraps faults in the layout only. One in a value, such as an unknown tag, comes as it is.
            throw new IOException("config.yml cannot be read: " + reason(invalid, text), invalid);
        }
        refuseNameTwice(text, settings);
        return Optional.of(settings);
    }

    /** Reads a text again that Bukkit has read, only to find a name that stands twice at one place. */
    private static void refuseNameTwice(String text, FileConfiguration settings) throws NameTwice {
        LoaderOptions strict = new LoaderOptions();
        strict.setAllowDuplicateKeys(false);
        strict.setCodePointLimit(Integer.MAX_VALUE);
        strict.setMaxAliasesForCollections(Integer.MAX_VALUE);
        try {
            new Yaml(new SafeConstructor(strict)).load(text);
        } catch (DuplicateKeyException twice) {
            throw new NameTwice(settings, twice);
        } catch (RuntimeException other) {
            // Bukkit accepts more than this reader in places, and its word counts.
        }
    }

    /** Renames the damaged file to the first free name, which never replaces an earlier one. */
    private boolean setAside(String fault) {
        for (int number = 1; ; number++) {
            Path kept = path.resolveSibling("config-damaged-" + number + ".yml");
            try {
                Files.move(path, kept);
                log.warning(fault + ". It is kept unchanged as " + kept + ", and the default rules are in force. To get your "
                        + "rules back, repair that file, put it back as " + path + " and restart the server.");
                return true;
            } catch (FileAlreadyExistsException earlier) {
                // The next number may be free.
            } catch (IOException failed) {
                log.warning(fault + ". It could not be renamed either: " + reason(failed) + ". So " + path + " stays as it is, "
                        + "and the default rules are in force without being saved. Repair the file and restart the server.");
                return false;
            }
        }
    }

    private Optional<String> write(FileConfiguration settings) {
        try {
            replace(settings.saveToString());
            return Optional.empty();
        } catch (IOException failed) {
            return Optional.of("config.yml cannot be written: " + reason(failed));
        }
    }

    /** Puts a new text in the place of the old one. The file keeps its owner and permissions, and a link stays a link. */
    private void replace(String text) throws IOException {
        if (Files.notExists(path)) {
            Files.createDirectories(path.getParent());
            Files.writeString(path, text);
            return;
        }
        Path file = path.toRealPath();
        if (!Files.isWritable(file)) {
            throw new AccessDeniedException(file.toString(), null, "it is write-protected");
        }
        Path next = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.copy(file, next, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.writeString(next, text);
            if (!hasAccessOf(file, next) || !moved(next, file)) {
                // The file belongs to another account or is mounted by itself. There is room to write into it, because the
                // same text has just found some.
                Files.writeString(file, text);
            }
        } finally {
            Files.deleteIfExists(next);
        }
    }

    /** Whether the new file has the owner, group and permissions of the old one. Windows gives both those of the folder. */
    private static boolean hasAccessOf(Path file, Path next) throws IOException {
        PosixFileAttributeView view = Files.getFileAttributeView(next, PosixFileAttributeView.class);
        if (view == null) {
            return true;
        }
        PosixFileAttributes now = view.readAttributes();
        PosixFileAttributes before = Files.readAttributes(file, PosixFileAttributes.class);
        return now.owner().equals(before.owner()) && now.group().equals(before.group())
                && now.permissions().equals(before.permissions());
    }

    /** Replaces the old file with the new one in one step, or returns false where the disk does not allow that. */
    private static boolean moved(Path next, Path file) throws IOException {
        try {
            Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (FileSystemException refused) {
            return false;
        }
    }

    /** Why the disk refused, without the path, which a caller names if it matters. */
    private static String reason(IOException refused) {
        if (refused instanceof FileSystemException fault) {
            if (fault.getReason() != null) {
                return fault.getReason();
            }
            return fault instanceof AccessDeniedException ? "access denied" : fault.getClass().getSimpleName();
        }
        return refused.getMessage();
    }

    /** What is wrong with the text and in which line, as far as the YAML reader knows. */
    private static String reason(Exception invalid, String text) {
        boolean wrapped = invalid instanceof InvalidConfigurationException && invalid.getCause() != null;
        Throwable fault = wrapped ? invalid.getCause() : invalid;
        if (fault instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
            String problem = "line " + line(marked.getProblemMark()) + ": " + marked.getProblem();
            Mark begin = marked.getContextMark();
            return begin == null ? problem : problem + ", " + marked.getContext() + " that begins in line " + line(begin);
        }
        if (fault instanceof ReaderException unprintable) {
            // The reader names a position too, but counts it from the part of the text that it has read last.
            int character = unprintable.getCodePoint();
            long line = text.substring(0, text.indexOf(character) + 1).lines().count();
            return "line %d: YAML does not allow the character U+%04X".formatted(line, character);
        }
        return "it holds no valid settings (" + fault.getMessage() + ")";
    }

    private static int line(Mark mark) {
        return mark.getLine() + 1;
    }

    /** Refuses a file that Bukkit reads although a name stands twice at one place, and holds what Bukkit made of it. */
    private static final class NameTwice extends IOException {
        private final transient FileConfiguration settings;

        NameTwice(FileConfiguration settings, DuplicateKeyException twice) {
            super("config.yml holds a name twice (line " + line(twice.getProblemMark()) + ": " + twice.getProblem()
                    + "), and a save would drop the first one", twice);
            this.settings = settings;
        }
    }
}
