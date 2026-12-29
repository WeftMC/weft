package weft.skript.compile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** That a line can say what its classes lack or call otherwise. */
class TreeTest {

    private final Line before = Releases.now();

    @AfterEach
    void back() {
        Releases.set(this.before);
    }

    private static class Loop {
        private final String text = "a";
        private final boolean single = true;

        private int count() {
            return 3;
        }
    }

    private static final class Inner extends Loop {
    }

    @Test
    void asIsWithoutALine() {
        assertEquals("a", Tree.get(new Inner(), "text"));
        assertEquals(3, Tree.call(new Inner(), "count"));
        assertThrows(IllegalStateException.class, () -> Tree.get(new Inner(), "keyed"));
        assertThrows(IllegalStateException.class, () -> Tree.call(new Inner(), "size"));
    }

    @Test
    void lineSaysWhatIsDifferent() {
        Releases.set(new Line("0.1") {
            @Override
            public Map<String, Object> lacks() {
                return Map.of("Loop.keyed", false, "Inner.size", 7, "Other.gone", 1);
            }

            @Override
            public Map<String, String> others() {
                return Map.of("Loop.iterableSingle", "single", "Loop.amount", "count");
            }
        });
        assertEquals(false, Tree.get(new Inner(), "keyed"));
        assertEquals(7, Tree.call(new Inner(), "size"));
        assertThrows(IllegalStateException.class, () -> Tree.call(new Loop(), "size"));
        assertThrows(IllegalStateException.class, () -> Tree.get(new Inner(), "gone"));
        assertTrue(Tree.is(new Inner(), "iterableSingle"));
        assertEquals(3, Tree.call(new Inner(), "amount"));
        assertEquals("a", Tree.get(new Inner(), "text"));
    }
}
