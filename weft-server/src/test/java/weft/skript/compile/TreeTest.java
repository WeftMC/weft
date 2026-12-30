package weft.skript.compile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    /**
     * The server thread meets values of new classes while this one reads what the property knows: PropertyMap.get puts them in. Before, the reading ended with an ArrayIndexOutOfBoundsException, or was without what had always been
     * in there. The map begins small again and again, because it is moved when it grows.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void whatTheServerThreadChangesMeanwhile(final boolean isMap) throws InterruptedException {
        final AtomicBoolean over = new AtomicBoolean();
        final Object[] now = new Object[1];
        final java.lang.invoke.VarHandle at = java.lang.invoke.MethodHandles.arrayElementVarHandle(Object[].class);
        at.setRelease(now, 0, start(isMap));
        final Thread server = new Thread(() -> {
            while (!over.get()) {
                final Object next = start(isMap);
                at.setRelease(now, 0, next);
                for (int i = 0; i < 200; ++i) {
                    if (isMap) {
                        ((Map<Object, Object>) next).put("more " + i, "it");
                    } else {
                        ((Collection<Object>) next).add("more " + i);
                    }
                    for (int k = 0; k < 20; ++k) {
                        Thread.onSpinWait();
                    }
                }
                java.util.concurrent.locks.LockSupport.parkNanos(20_000L);
            }
        }, "test server");
        server.setDaemon(true);
        server.start();
        try {
            final long end = System.nanoTime() + 1_500_000_000L;
            int read = 0;
            while (System.nanoTime() < end || read < 200) {
                final List<Object> all = new ArrayList<>();
                Tree.children(at.getAcquire(now, 0), all::add);
                for (int i = 0; i < 12; ++i) {
                    assertTrue(all.contains("first " + i), () -> "not all of it: " + all);
                    assertTrue(!isMap || all.contains("value " + i), () -> "not all of it: " + all);
                }
                ++read;
            }
        } finally {
            over.set(true);
            server.join(10_000L);
        }
    }

    private static Object start(final boolean isMap) {
        final Map<Object, Object> map = new HashMap<>();
        for (int i = 0; i < 12; ++i) {
            map.put("first " + i, "value " + i);
        }
        return isMap ? map : new HashSet<>(map.keySet());
    }

    @Test
    void whatNobodyChangesIsReadInItsOrder() {
        final Map<Object, Object> map = new java.util.LinkedHashMap<>();
        map.put("a", 1);
        map.put("b", null);
        final List<Object> all = new ArrayList<>();
        Tree.children(map, all::add);
        assertEquals(java.util.Arrays.asList("a", "b", 1, null), all);
        all.clear();
        Tree.children(List.of("x", "y"), all::add);
        assertEquals(List.of("x", "y"), all);
        all.clear();
        Tree.children(new java.util.AbstractList<Object>() { // made anew by each reading
            @Override
            public Object get(final int index) {
                return new StringBuilder("new").append(index);
            }

            @Override
            public int size() {
                return 2;
            }
        }, all::add);
        assertEquals("[new0, new1]", all.toString());
    }
}
