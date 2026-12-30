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

/** What the line of 2.16.2 says, the only one before 2.17 that starts on this Minecraft. */
class Lines16Test {

    private static final String RELEASE = "2.16.2";

    @Test
    void allParts() {
        final Line line = line(RELEASE);
        assertEquals("2.16", line.toString());
        assertTrue(line.isRead(RELEASE));
        assertNotNull(SkriptPatches.table(RELEASE));
        assertEquals(line("2.17.2").forCode(), line.forCode());
        assertEquals(Set.of(SkriptPatches.START), line.idle()); // the server thread itself loads the aliases
        assertEquals(Map.of("lambda$static$5", "lambda$static$0"), line.renamed(RELEASE, "ch/njol/skript/variables/Variables"));
        assertFalse(line.argumentsByPlace());
        assertTrue(line.knowsAttempts());
        assertTrue(line.clonesArguments());
        assertNull(Releases.of("2.18.0"));
    }

    @Test
    void theFolders() {
        assertEquals(List.of("weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", "weft/skript/code215/", "weft/skript/code/"), line(RELEASE).folders());
    }

    @Test
    void whatHasMovedIsKnownUnderItsNewName() {
        final String expressions = "org.skriptlang.skript.common.properties.elements.expressions.";
        final Line line = line(RELEASE);
        assertEquals(Known.CLASSES.size(), line.known().size());
        assertTrue(line.known().containsAll(List.of(expressions + "PropExprName", expressions + "PropExprWXYZ")));
        assertFalse(line.known().contains("org.skriptlang.skript.common.properties.expressions.PropExprName"));
        assertEquals("org.skriptlang.skript.common.properties.expressions.PropExprName", line.sameAs(expressions + "PropExprName"));
        assertEquals("ch.njol.skript.expressions.ExprLore", line.sameAs("org.skriptlang.skript.bukkit.item.elements.ExprLore"));
        assertEquals("ch.njol.skript.lang.Variable", line.sameAs("ch.njol.skript.lang.Variable"));
        assertTrue(line.usesLocals().contains("org.skriptlang.skript.bukkit.entity.elements.effects.EffTeleport"));
    }

    private static Line line(final String release) {
        final Line line = Releases.of(release);
        assertNotNull(line, release);
        return line;
    }
}
