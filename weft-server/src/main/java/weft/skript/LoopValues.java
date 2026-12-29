package weft.skript;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * The values of a list that is looped. Skript notes the names at the start, and asks for each value when its turn comes: what
 * the lines of the loop change is seen by the rest of it. As long as nothing has changed the values from the start are those.
 */
public final class LoopValues implements Iterator<Object> {

    private final String[] keys;
    private final Object[] values;
    /** Whether the values are still those of the start. False once is false for ever. */
    private final BooleanSupplier same;
    /** The value that a name has now, null for none. */
    private final Function<String, Object> now;
    /** What the loop gets, null if it does not get this one. */
    private final BiFunction<String, Object, Object> pair;
    private boolean changed;
    private int at;
    private Object next;

    /** @param values the ones of these names at the start, or null if all of them have to be asked for */
    public LoopValues(final String[] keys, final Object[] values, final BooleanSupplier same, final Function<String, Object> now, final BiFunction<String, Object, Object> pair) {
        this.keys = keys;
        this.values = values;
        this.same = same;
        this.now = now;
        this.pair = pair;
        this.changed = values == null;
    }

    /** For the check: the names that have a value at the start. */
    public List<String> keysOfNow() {
        final List<String> out = new ArrayList<>();
        for (int i = 0; i < this.keys.length; ++i) {
            if (this.keys[i] != null && (this.values == null ? this.now.apply(this.keys[i]) : this.values[i]) != null) {
                out.add(this.keys[i]);
            }
        }
        return out;
    }

    @Override
    public boolean hasNext() {
        while (this.next == null && this.at < this.keys.length) {
            final int at = this.at++;
            final String key = this.keys[at];
            // the value that the name of the list has itself is not one of the list
            if (key != null) {
                this.changed = this.changed || !this.same.getAsBoolean();
                final Object value = this.changed ? this.now.apply(key) : this.values[at];
                if (value != null) {
                    this.next = this.pair.apply(key, value);
                }
            }
        }
        return this.next != null;
    }

    @Override
    public Object next() {
        if (!this.hasNext()) {
            throw new NoSuchElementException();
        }
        final Object next = this.next;
        this.next = null;
        return next;
    }
}
