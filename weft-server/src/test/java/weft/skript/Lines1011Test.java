package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** Which release of 2.10 to 2.12 gets which replacements: the ones of a newer release do another thing. */
class Lines1011Test {

    private static final String COMMON = "weft/skript/code/";

    @Test
    void foldersOfEveryRelease() {
        final Map<String, List<String>> folders = Map.of(
            "2.12.2", List.of("212", "2131", "213"),
            "2.12.1", List.of("212", "2131", "213"),
            "2.12.0", List.of("212", "2131", "213"),
            "2.11.2", List.of("211", "212", "2131", "213"),
            "2.11.1", List.of("2111", "211", "212", "2131", "213"),
            "2.11.0", List.of("2110", "2111", "211", "212", "2131", "213"),
            "2.10.2", List.of("2110", "2111", "211", "212", "2131", "213"),
            "2.10.1", List.of("2101", "2110", "2111", "211", "212", "2131", "213"),
            "2.10.0", List.of("2101", "2110", "2111", "211", "212", "2131", "213"));
        folders.forEach((release, own) -> {
            final List<String> all = new java.util.ArrayList<>(own.stream().map(folder -> "weft/skript/code" + folder + '/').toList());
            all.add(COMMON);
            assertEquals(all, line(release).folders(), release);
        });
    }

    @Test
    void whatTheCompilerAsks() {
        for (final String release : List.of("2.10.0", "2.10.1", "2.10.2", "2.11.0", "2.11.1", "2.11.2", "2.12.0", "2.12.2")) {
            final Line line = line(release);
            final boolean old = !release.startsWith("2.12");
            // up to 2.11.1 a calculation keeps the operation of its first values
            assertEquals(old && !release.equals("2.11.2"), line.keepsOperation(), release);
            // the UUID of an entity was a text before 2.11
            assertEquals(release.startsWith("2.10"), line.idIsText(), release);
            assertEquals(old ? "weft$chosen" : null, line.ofChosen(), release);
            assertEquals(old ? "ch.njol.skript.lang.util.ConvertedExpression" : "ch.njol.skript.expressions.base.WrapperExpression$1",
                line.sameAs("ch.njol.skript.expressions.base.WrapperExpression$1"), release);
            assertEquals("ch.njol.skript.lang.Variable", line.sameAs("ch.njol.skript.lang.Variable"), release);
            assertEquals(old ? "isVariableLoop" : null, line.others().get("ExprLoopValue.isKeyedLoop"), release);
            assertEquals(old ? Boolean.FALSE : null, line.lacks().get("SecLoop.keyed"), release);
        }
    }

    @Test
    void everyReleaseHasATableAndAllParts() {
        for (final String release : List.of("2.10.0", "2.10.1", "2.10.2", "2.11.0", "2.11.1", "2.11.2", "2.12.0", "2.12.1", "2.12.2")) {
            assertTrue(line(release).isRead(release), release);
            assertNotNull(SkriptPatches.table(release), release);
            assertEquals(SkriptPatches.items("2.14.3"), SkriptPatches.items(release), release);
        }
        assertNull(SkriptPatches.table("2.10.3"));
        assertNull(SkriptPatches.table("2.11.3"));
        assertNull(SkriptPatches.table("2.12.3"));
    }

    @Test
    void whatIsNotThereStandsAside() throws Exception {
        for (final String release : List.of("2.10.0", "2.11.0", "2.12.0", "2.12.2")) {
            final Sums sums = Sums.of(release);
            // the parts that stand in for these
            for (final String name : List.of("ch/njol/skript/conditions/CondContains", "ch/njol/skript/lang/function/FunctionReference", "ch/njol/skript/util/slot/Slot")) {
                assertTrue(sums.changed().contains(name), release + ' ' + name);
            }
            line(release).leavesOut().forEach(name -> assertFalse(sums.all().containsKey(name), release + ' ' + name));
            assertFalse(sums.changed().contains("ch/njol/skript/entity/EntityData$EntityDataInfo"), release);
        }
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
