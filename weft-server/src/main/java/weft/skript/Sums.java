package weft.skript;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The table of a release of Skript, {@code resources/weft/skript/<release>.sums}, made by {@link PatchCheck} from its jar.
 *
 * @param all     name to {@link weft.compat.ClassSum} for every class that is changed or relied on
 * @param changed those that get a replacement
 */
public record Sums(Map<String, String> all, List<String> changed) {

    /** Only for releases that a {@link weft.skript.line.Line} names. */
    static Sums of(final String release) {
        final Map<String, String> all = new LinkedHashMap<>();
        final List<String> changed = new ArrayList<>();
        try (final InputStream in = Sums.class.getResourceAsStream("/weft/skript/" + release + ".sums")) {
            if (in == null) {
                throw new IOException("no table for Skript " + release);
            }
            for (final String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (!line.startsWith("#")) {
                    final String[] parts = line.split(" ");
                    all.put(parts[2], parts[0]);
                    if (parts[1].equals("+")) {
                        changed.add(parts[2]);
                    }
                }
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Sums(all, changed);
    }
}
