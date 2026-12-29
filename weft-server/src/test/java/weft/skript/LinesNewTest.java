package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import weft.skript.compile.Known;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** What the lines from 2.12 on say about functions, names of variables and members. A wrong answer changes what a script gets. */
class LinesNewTest {

    @Test
    void theLineThatEverythingWasWrittenAgainst() {
        final Line line = line("2.14.3");
        assertEquals(List.of("weft/skript/code/"), line.folders());
        assertEquals(Known.CLASSES, line.known());
        assertEquals(Known.BEHIND, line.behind());
        assertEquals("2.14", line.toString());
        assertTrue(line.others().isEmpty());
        assertTrue(line.lacks().isEmpty());
        assertTrue(line.idle().isEmpty());
        assertTrue(line.leavesOut().isEmpty());
        assertFalse(line.argumentsByPlace());
        assertTrue(line.forCode().contains("org/skriptlang/skript/common/function/FunctionReference"));
        assertNotNull(SkriptPatches.table("2.14.3"));
    }

    @Test
    void emptyEndsOfNamesAreKeptFrom215On() {
        for (final String release : List.of("2.10.0", "2.12.2", "2.13.0", "2.14.0", "2.14.3")) {
            assertFalse(line(release).keepsEmptyEnd(), release);
        }
        for (final String release : List.of("2.15.0", "2.15.4", "2.16.0", "2.16.2", "2.17.0", "2.17.2")) {
            assertTrue(line(release).keepsEmptyEnd(), release);
        }
    }

    @Test
    void callsOfFunctionsUpTo212() {
        for (final String release : List.of("2.10.0", "2.10.2", "2.11.0", "2.11.1", "2.11.2", "2.12.0", "2.12.2")) {
            final Line line = line(release);
            assertTrue(line.argumentsByPlace(), release);
            assertEquals("ch/njol/skript/lang/function/FunctionReference", line.reference(), release);
            assertTrue(line.forCode().contains(line.reference()), release);
            assertEquals("getOperation", line.others().get("OperationInfo.operation"), release);
            assertEquals("parameters", line.others().get("FunctionReference.cachedArguments"), release);
            assertTrue(line.known().contains("ch.njol.skript.expressions.ExprName"), release);
            assertFalse(line.known().contains("org.skriptlang.skript.common.properties.expressions.PropExprName"), release);
            assertFalse(line.paths().contains("org/skriptlang/skript/common/function/FunctionReference"), release);
        }
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
