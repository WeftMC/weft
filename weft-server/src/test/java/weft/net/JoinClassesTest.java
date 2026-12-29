package weft.net;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The list of the classes that are made ready before the first player joins. */
class JoinClassesTest {

    /** On Java 25 the queues that Netty brings along make the JVM warn of {@code sun.misc.Unsafe} as soon as one of them starts. Netty itself takes others there, so on Paper nobody sees that. */
    @Test
    void nothingThatOnlyOlderJavaUsesIsStarted() throws Exception {
        final List<String> names;
        try (final BufferedReader lines = new BufferedReader(new InputStreamReader(JoinWarmup.class.getResourceAsStream("/weft/join-classes.txt"), StandardCharsets.UTF_8))) {
            names = lines.lines().toList();
        }
        assertTrue(names.size() > 600, names.size() + " names");
        assertEquals(List.of(), names.stream().filter(name -> name.contains(".jctools.")).toList());
    }
}
