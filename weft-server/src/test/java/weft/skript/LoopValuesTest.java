package weft.skript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

/** A loop over a list variable up to 2.13: the names are those of the start, a value is the one that the name has when its turn comes. */
class LoopValuesTest {

    private final Map<String, Object> list = new HashMap<>(Map.of("1", "a", "2", "b", "3", "c"));
    private final List<String> asked = new ArrayList<>();
    private boolean same = true;

    private LoopValues loop(final String[] keys, final Object[] values) {
        return new LoopValues(keys, values, () -> this.same, key -> {
            this.asked.add(key);
            return this.list.get(key);
        }, (key, value) -> value.equals("no") ? null : key + '=' + value);
    }

    private LoopValues loop() {
        return this.loop(new String[] {"1", "2", "3"}, new Object[] {"a", "b", "c"});
    }

    private static List<Object> rest(final LoopValues loop) {
        final List<Object> out = new ArrayList<>();
        loop.forEachRemaining(out::add);
        return out;
    }

    @Test
    void nothingIsAskedWhileNothingChanges() {
        assertEquals(List.of("1=a", "2=b", "3=c"), rest(this.loop()));
        assertEquals(List.of(), this.asked);
    }

    @Test
    void whatTheLoopChangesIsSeenByTheRestOfIt() {
        final LoopValues loop = this.loop();
        assertEquals("1=a", loop.next());
        this.list.put("2", "new");
        this.list.remove("3");
        this.list.put("4", "is no name of the start");
        this.same = false;
        assertEquals(List.of("2=new"), rest(loop));
        assertEquals(List.of("2", "3"), this.asked);
    }

    @Test
    void onceChangedStaysChanged() {
        final LoopValues loop = this.loop();
        this.same = false;
        assertEquals("1=a", loop.next());
        // the count of the changes may be the one of the start again
        this.same = true;
        this.list.put("3", "new");
        assertEquals(List.of("2=b", "3=new"), rest(loop));
    }

    @Test
    void theValueIsTakenWhenItsTurnComesAndOnlyOnce() {
        final LoopValues loop = this.loop(new String[] {"1", "2"}, null);
        assertTrue(loop.hasNext());
        assertTrue(loop.hasNext());
        this.list.put("1", "too late");
        assertEquals("1=a", loop.next());
        this.list.put("2", "in time");
        assertEquals("2=in time", loop.next());
        assertEquals(List.of("1", "2"), this.asked);
        assertFalse(loop.hasNext());
        assertThrows(NoSuchElementException.class, loop::next);
    }

    @Test
    void namesWithoutAValueAndValuesThatDoNotFitAreLeftOut() {
        this.list.put("2", "no");
        final LoopValues loop = this.loop(new String[] {null, "1", "2", "gone", "3"}, null);
        assertEquals(List.of("1", "2", "3"), loop.keysOfNow());
        assertEquals(List.of("1=a", "3=c"), rest(loop));
    }
}
