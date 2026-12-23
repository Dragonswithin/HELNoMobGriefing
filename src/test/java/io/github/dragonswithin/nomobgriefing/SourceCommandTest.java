package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves that {@code /nmg source} and the usage of {@code /nmg} offer the plugin's source, whoever asks. The GNU Affero
 * General Public License wants that for players who use a modified version over a network.
 */
class SourceCommandTest {
    private static final String SOURCE = "Source (AGPLv3): https://github.com/Dragonswithin/HELNoMobGriefing";

    @TempDir
    private Path folder;

    @Test
    void theSourceIsOffered() {
        GriefingConfigFixture server = GriefingConfigFixture.startedIn(folder, "config-version: 3\n", "world");

        assertEquals(List.of(SOURCE), server.nmg("source"));
        assertEquals(SOURCE, server.nmg().getFirst());
    }
}
