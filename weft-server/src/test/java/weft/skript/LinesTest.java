package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import weft.compat.ClassTemplate;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** Whether the tables of the releases fit to the replacements and to what the lines say. Whether they fit to Skript says {@link PatchCheck}. */
class LinesTest {

    @Test
    void everyReleaseHasItsLine() {
        for (final String release : List.of("2.10.0", "2.10.2", "2.11.0", "2.11.2", "2.12.0", "2.12.1", "2.12.2", "2.13.0", "2.13.2", "2.14.0", "2.14.2", "2.14.3", "2.15.0", "2.15.4", "2.16.0", "2.16.2", "2.17.0", "2.17.2")) {
            assertEquals(release.substring(0, release.lastIndexOf('.')), String.valueOf(Releases.of(release)));
        }
        assertNull(Releases.of("2.8.7"));
        assertNull(Releases.of("2.1.0"));
        assertNull(Releases.of("2.9.5"));
        assertNull(Releases.of("2.18.0"));
        assertNull(SkriptPatches.table("2.12.3"));
        assertNull(SkriptPatches.table("2.14.4"));
        assertNull(SkriptPatches.table("2.14.3-SNAPSHOT"));
    }

    @Test
    void tablesAreWhole() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then
        final Set<String> all = classes();
        for (final Line line : Releases.all()) {
            final Set<String> changed = changed(line, all);
            for (final String release : line.releases().stream().filter(line::isRead).toList()) {
                final Sums sums = Sums.of(release);
                assertEquals(changed, new TreeSet<>(sums.changed()), release + ": run PatchCheck again");
                assertTrue(sums.all().keySet().containsAll(line.paths()), release + ": run PatchCheck again");
                assertTrue(sums.changed().containsAll(line.forCode()), release);
                assertTrue(sums.changed().containsAll(line.forStart()), release);
                sums.all().values().forEach(sum -> assertTrue(sum.matches("[0-9a-f]{16}"), release));
                assertFalse(SkriptPatches.items(release).isEmpty());
            }
        }
    }

    /** The name of the variable that keeps the cooldown of a command may have a local variable in it, and is asked for by this element. */
    @Test
    void cooldownsAskForLocalVariables() {
        for (final Line line : Releases.all()) {
            assertTrue(line.usesLocals().contains("ch.njol.skript.expressions.ExprCmdCooldownInfo"), String.valueOf(line));
        }
    }

    @Test
    void theFolderOfALineComesFirst() {
        final List<String> folders = List.of("weft/skript/code210/", "weft/skript/code/");
        assertEquals("ch/njol/skript/Skript", ClassTemplate.original("weft/skript/code210/ch/njol/skript/Skript", folders));
        assertEquals("ch/njol/skript/Skript", ClassTemplate.original("weft/skript/code/ch/njol/skript/Skript", folders));
        assertEquals("weft/skript/code29/ch/njol/skript/Skript", ClassTemplate.original("weft/skript/code29/ch/njol/skript/Skript", folders));
        Releases.all().forEach(line -> assertEquals("weft/skript/code/", line.folders().get(line.folders().size() - 1)));
    }

    private static Set<String> changed(final Line line, final Set<String> all) throws Exception {
        final Map<String, List<byte[]>> templates = new TreeMap<>();
        for (final String folder : line.folders()) {
            for (final String name : all) {
                if (name.startsWith(folder) && name.indexOf('/', folder.length()) > 0) {
                    templates.computeIfAbsent(name.substring(folder.length()), n -> new ArrayList<>()).add(bytes(name));
                }
            }
        }
        final Set<String> changed = new TreeSet<>();
        templates.forEach((name, own) -> {
            if (ClassTemplate.changes(own, line.folders())) {
                changed.add(name);
            }
        });
        changed.removeAll(line.leavesOut());
        return changed;
    }

    private static byte[] bytes(final String name) throws Exception {
        try (InputStream in = LinesTest.class.getResourceAsStream('/' + name + ".class")) {
            assertNotNull(in, name);
            return in.readAllBytes();
        }
    }

    /** All classes of Weft for Skript, from where this one's neighbours are: a jar or a folder. */
    private static Set<String> classes() throws Exception {
        final Path from = Path.of(SkriptPatches.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final Set<String> out = new TreeSet<>();
        if (Files.isDirectory(from)) {
            try (Stream<Path> files = Files.walk(from.resolve("weft/skript"))) {
                files.map(file -> from.relativize(file).toString().replace('\\', '/')).forEach(out::add);
            }
        } else {
            try (JarFile jar = new JarFile(from.toFile())) {
                jar.stream().forEach(entry -> out.add(entry.getName()));
            }
        }
        out.removeIf(name -> !name.startsWith("weft/skript/") || !name.endsWith(".class"));
        final Set<String> names = new TreeSet<>();
        out.forEach(name -> names.add(name.substring(0, name.length() - 6)));
        return names;
    }
}
