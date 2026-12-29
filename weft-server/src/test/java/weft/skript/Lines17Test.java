package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** What the lines of 2.17 say. All of them get everything that 2.16.2 gets; 2.17.2 finds the closest type of an entity by itself. */
class Lines17Test {

    private static final List<String> ALL = List.of("2.17.0", "2.17.1", "2.17.2");
    private static final String OLD_TYPE = "ch.njol.skript.entity.SimpleEntityData";
    private static final String TYPE = "org.skriptlang.skript.bukkit.entity.data.SimpleEntityData";

    @Test
    void allPartsForAll() {
        final Line before = line("2.16.2");
        for (final String release : ALL) {
            final Line line = line(release);
            assertEquals("2.17", line.toString());
            assertTrue(line.isRead(release), release);
            assertNotNull(SkriptPatches.table(release), release);
            assertEquals(before.forCode(), line.forCode(), release);
            assertEquals(before.forStart(), line.forStart(), release);
            assertEquals(before.known(), line.known(), release);
            assertEquals(before.others(), line.others(), release);
            assertEquals(before.lacks(), line.lacks(), release);
            assertEquals(before.renamed("2.16.2", "ch/njol/skript/variables/Variables"), line.renamed(release, "ch/njol/skript/variables/Variables"), release);
            assertTrue(line.clonesArguments(), release);
            assertTrue(line.knowsAttempts(), release);
            assertTrue(line.keepsEmptyEnd(), release);
            assertFalse(line.argumentsByPlace(), release);
        }
        assertEquals(Set.of(SkriptPatches.START), line("2.17.0").idle());
        assertEquals(Set.of(SkriptPatches.START), line("2.17.1").idle());
        assertEquals(Set.of(SkriptPatches.START, SkriptPatches.MATCH), line("2.17.2").idle());
    }

    /** A release that nobody has read runs unchanged, also one of this line. */
    @Test
    void theNextOneIsLeftAlone() {
        assertFalse(line("2.17.3").isRead("2.17.3"));
        assertNull(SkriptPatches.table("2.17.3"));
        assertNull(Releases.of("2.18.0"));
    }

    @Test
    void theFoldersOfEach() {
        final List<String> before = line("2.16.2").folders();
        for (final String release : ALL) {
            final List<String> folders = line(release).folders();
            assertEquals(release.equals("2.17.2") ? "weft/skript/code2172/" : "weft/skript/code2171/", folders.get(0), release);
            assertEquals("weft/skript/code217/", folders.get(1), release);
            assertEquals(before, folders.subList(2, folders.size()), release);
        }
    }

    @Test
    void theTypesOfEntitiesHaveMoved() {
        for (final String release : ALL) {
            final Line line = line(release);
            assertEquals(OLD_TYPE, line.sameAs(TYPE), release);
            assertEquals("ch.njol.skript.expressions.ExprLore", line.sameAs("org.skriptlang.skript.bukkit.item.elements.ExprLore"), release);
            assertTrue(line.behind().contains(TYPE), release);
            assertFalse(line.behind().contains(OLD_TYPE), release);
            assertTrue(line.leavesOut().contains(OLD_TYPE.replace('.', '/')), release);
        }
        assertEquals(TYPE, line("2.16.2").sameAs(TYPE));
        assertTrue(line("2.16.2").behind().contains(OLD_TYPE));
    }

    /** The name of the variable that keeps a cooldown can have a local variable in it, and nothing in the tree of the script shows that. */
    @Test
    void cooldownsAskForLocalVariables() {
        for (final String release : ALL) {
            final Set<String> names = line(release).usesLocals();
            assertTrue(names.contains("org.skriptlang.skript.bukkit.command.elements.expressions.ExprCmdCooldownInfo"), release);
            assertTrue(names.contains("org.skriptlang.skript.bukkit.command.elements.effects.EffCancelCooldown"), release);
            assertTrue(names.containsAll(line("2.16.2").usesLocals()), release);
        }
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
