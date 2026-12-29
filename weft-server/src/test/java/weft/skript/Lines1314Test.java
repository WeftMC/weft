package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import weft.skript.compile.Known;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** Which release of 2.13 and 2.14 gets which replacements, and what the values of a loop are up to 2.13. */
class Lines1314Test {

    private static final String COMMON = "weft/skript/code/";
    private static final String OF_213 = "weft/skript/code213/";
    private static final String NEW_REFERENCE = "org/skriptlang/skript/common/function/FunctionReference";
    private static final String OLD_REFERENCE = "ch/njol/skript/lang/function/FunctionReference";

    @Test
    void foldersOfEveryRelease() {
        final Map<String, List<String>> folders = Map.of(
            "2.13.0", List.of("weft/skript/code2131/", OF_213, COMMON),
            "2.13.1", List.of("weft/skript/code2131/", OF_213, COMMON),
            "2.13.2", List.of(OF_213, COMMON),
            "2.14.0", List.of("weft/skript/code2140/", COMMON),
            "2.14.1", List.of(COMMON),
            "2.14.2", List.of(COMMON),
            "2.14.3", List.of(COMMON));
        folders.forEach((release, all) -> {
            assertEquals(all, line(release).folders(), release);
            assertTrue(line(release).isRead(release), release);
            assertNotNull(SkriptPatches.table(release), release);
            assertTrue(line(release).idle().isEmpty(), release);
        });
        // one that is not out yet is taken for the last one, and stays as it is
        assertEquals(List.of(OF_213, COMMON), line("2.13.3").folders());
        assertEquals(List.of(COMMON), line("2.14.4").folders());
        assertFalse(line("2.13.3").isRead("2.13.3"));
        assertNull(SkriptPatches.table("2.13.3"));
        assertNull(SkriptPatches.table("2.14.4"));
    }

    @Test
    void whatTheCompilerAsksOf213() {
        for (final String release : List.of("2.13.0", "2.13.1", "2.13.2")) {
            final Line line = line(release);
            assertEquals(OLD_REFERENCE, line.reference(), release);
            assertTrue(line.forCode().contains(OLD_REFERENCE), release);
            assertFalse(line.paths().contains(NEW_REFERENCE), release);
            assertTrue(line.leavesOut().contains(NEW_REFERENCE), release);
            assertTrue(line.argumentsByPlace(), release);
            assertEquals("function", line.others().get("FunctionReference.cachedFunction"), release);
            assertEquals("parameters", line.others().get("FunctionReference.cachedArguments"), release);
            // records already, and a parameter has a name()
            assertNull(line.others().get("OperationInfo.operation"), release);
            assertNull(line.others().get("Parameter.name"), release);
            assertFalse(line.keepsEmptyEnd(), release);
            assertNull(line.ofChosen(), release);
            // the old class or the one for properties, as config.sk says
            for (final String name : List.of("ch.njol.skript.expressions.ExprName", "org.skriptlang.skript.common.properties.expressions.PropExprName", "ch.njol.skript.expressions.ExprCoordinate",
                "ch.njol.skript.expressions.ExprXYZComponent")) {
                assertTrue(line.known().contains(name), release + ' ' + name);
            }
            assertFalse(line.known().contains("org.skriptlang.skript.common.properties.expressions.PropExprWXYZ"), release);
            for (final String name : List.of("ch.njol.skript.conditions.CondContains", "org.skriptlang.skript.common.properties.conditions.PropCondContains")) {
                assertTrue(line.behind().contains(name), release + ' ' + name);
            }
        }
    }

    @Test
    void whatTheCompilerAsksOf214() {
        for (final String release : List.of("2.14.0", "2.14.1", "2.14.2", "2.14.3")) {
            final Line line = line(release);
            assertEquals(NEW_REFERENCE, line.reference(), release);
            assertFalse(line.argumentsByPlace(), release);
            assertEquals(Known.CLASSES, line.known(), release);
            assertEquals(Known.BEHIND, line.behind(), release);
            assertTrue(line.others().isEmpty(), release);
        }
    }

    @Test
    void changedClassesOfEachRelease() {
        for (final String release : List.of("2.13.0", "2.13.1", "2.13.2")) {
            final var changed = Sums.of(release).changed();
            assertTrue(changed.containsAll(List.of(OLD_REFERENCE, "ch/njol/skript/conditions/CondContains", "ch/njol/skript/util/slot/Slot", "org/skriptlang/skript/lang/properties/PropertyBaseExpression",
                "org/skriptlang/skript/common/properties/conditions/PropCondContains", "org/skriptlang/skript/bukkit/base/types/SlotClassInfo$SlotNameHandler")), release);
            assertFalse(changed.contains(NEW_REFERENCE), release);
        }
        for (final String release : List.of("2.14.0", "2.14.1", "2.14.2")) {
            // in 2.14.0 it can still say which function it calls
            assertEquals(Sums.of("2.14.3").changed(), Sums.of(release).changed(), release);
        }
    }

    /** A loop over a list variable up to 2.13: the names of the start, the values of now. */
    @Test
    void valuesOfALoop() {
        final Map<String, Object> list = new TreeMap<>(Map.of("1", "a", "2", "b", "3", "c", "4", "d"));
        final int[] writes = {0};
        final int[] asked = {0};
        final LoopValues values = loop(list, writes, asked, true);
        final List<Object> seen = new ArrayList<>();
        seen.add(values.next());
        assertTrue(values.hasNext());
        seen.add(values.next());
        assertEquals(0, asked[0], "nothing was written, so nothing is asked");
        list.put("3", "other");
        list.remove("4");
        list.put("5", "e");
        ++writes[0];
        values.forEachRemaining(seen::add);
        assertEquals(List.of("1=a", "2=b", "3=other"), seen);
        assertEquals(2, asked[0]);
    }

    @Test
    void valuesOfALoopThatAreNotKnownAtTheStart() {
        final Map<String, Object> list = new TreeMap<>(Map.of("1", "a", "2", "b"));
        final int[] asked = {0};
        final LoopValues values = loop(list, new int[1], asked, false);
        assertEquals(List.of("1", "2"), values.keysOfNow());
        final List<Object> seen = new ArrayList<>();
        values.forEachRemaining(seen::add);
        assertEquals(List.of("1=a", "2=b"), seen);
        assertEquals(4, asked[0]);
    }

    private static LoopValues loop(final Map<String, Object> list, final int[] writes, final int[] asked, final boolean known) {
        final int start = writes[0];
        return new LoopValues(list.keySet().toArray(new String[0]), known ? list.values().toArray() : null, () -> writes[0] == start, key -> {
            ++asked[0];
            return list.get(key);
        }, (key, value) -> key + '=' + value);
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
