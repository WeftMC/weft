package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import weft.skript.compile.Known;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** What the lines of 2.15 and 2.16 say. All of them get everything that 2.14.3 gets, the code of triggers included. */
class Lines1516Test {

    private static final List<String> ALL = List.of("2.15.0", "2.15.1", "2.15.2", "2.15.3", "2.15.4", "2.16.0", "2.16.1", "2.16.2");

    @Test
    void allPartsForAll() {
        for (final String release : ALL) {
            final Line line = line(release);
            assertEquals(List.of(release.substring(0, 4)), List.of(line.toString()));
            assertTrue(line.isRead(release), release);
            assertNotNull(SkriptPatches.table(release), release);
            assertEquals(line.forCode(), line("2.14.3").forCode(), release);
            // from 2.16.2 on the server thread itself loads the aliases
            assertEquals(release.equals("2.16.2") ? Set.of(SkriptPatches.START) : Set.of(), line.idle(), release);
            assertEquals(Map.of("lambda$static$5", "lambda$static$0"), line.renamed(release, "ch/njol/skript/variables/Variables"), release);
            assertFalse(line.argumentsByPlace(), release);
            assertTrue(line.knowsAttempts(), release);
        }
        assertFalse(line("2.14.3").knowsAttempts());
        assertNull(Releases.of("2.18.0"));
    }

    @Test
    void theFoldersOfEach() {
        final String own = "weft/skript/code215/";
        final String all = "weft/skript/code/";
        assertEquals(List.of(own, all), line("2.15.0").folders());
        assertEquals(List.of("weft/skript/code2151/", own, all), line("2.15.1").folders());
        assertEquals(List.of("weft/skript/code2151/", own, all), line("2.15.2").folders());
        assertEquals(List.of("weft/skript/code2153/", own, all), line("2.15.3").folders());
        assertEquals(List.of("weft/skript/code2153/", own, all), line("2.15.4").folders());
        assertEquals(List.of("weft/skript/code216/", "weft/skript/code2153/", own, all), line("2.16.0").folders());
        assertEquals(List.of("weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", own, all), line("2.16.1").folders());
        assertEquals(List.of("weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", own, all), line("2.16.2").folders());
    }

    /** A function that is given a list may change it: from 2.15.1 on it gets copies of what is in there, as a variable does. */
    @Test
    void argumentsAreCopiedFrom2151On() {
        assertFalse(line("2.14.3").clonesArguments());
        assertFalse(line("2.15.0").clonesArguments());
        for (final String release : ALL.subList(1, ALL.size())) {
            assertTrue(line(release).clonesArguments(), release);
        }
        assertTrue(line("2.12.2").clonesArguments());
    }

    @Test
    void whatHasMovedIsKnownUnderItsNewName() {
        final String expressions = "org.skriptlang.skript.common.properties.elements.expressions.";
        for (final String release : ALL) {
            final Line line = line(release);
            assertEquals(Known.CLASSES.size(), line.known().size(), release);
            assertTrue(line.known().containsAll(List.of(expressions + "PropExprName", expressions + "PropExprWXYZ")), release);
            assertFalse(line.known().contains("org.skriptlang.skript.common.properties.expressions.PropExprName"), release);
            assertEquals("org.skriptlang.skript.common.properties.expressions.PropExprName", line.sameAs(expressions + "PropExprName"), release);
            assertEquals("ch.njol.skript.expressions.ExprLore", line.sameAs("org.skriptlang.skript.bukkit.item.elements.ExprLore"), release);
            assertEquals("ch.njol.skript.lang.Variable", line.sameAs("ch.njol.skript.lang.Variable"), release);
            assertEquals(release.startsWith("2.16"), line.usesLocals().contains("org.skriptlang.skript.bukkit.entity.elements.effects.EffTeleport"), release);
        }
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
