package weft.skript.code213.ch.njol.skript.lang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import weft.Verify;
import weft.Weft;
import weft.compat.ClassTemplate.Add;
import weft.skript.Changes;
import weft.skript.LoopValues;
import weft.skript.Name;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.lang.KeyedValue;
import weft.skript.code.ch.njol.skript.lang.VariableString;
import weft.skript.code.org.skriptlang.skript.lang.script.Script;
import weft.skript.code213.ch.njol.skript.variables.Variables;

/** A loop gets the names from the start, and each value when its turn comes. */
public abstract class Variable<T> implements Expression<T> {

    private Script script;
    private VariableString name;
    private boolean local;
    private boolean list;
    private Class<? extends T>[] types;

    public native Iterator<KeyedValue<T>> keyedIterator(Event event);

    public static native <T> T convertIfOldPlayer(String key, boolean local, Event event, T object);

    /** {@link #keyedIterator} without a chain of iterators, null if it has to be that one. */
    @Add
    @SuppressWarnings("unchecked")
    public Iterator<?> weft$values(final Event event) {
        if (!this.list || this.types.length != 1 || this.types[0] != Object.class) {
            return null;
        }
        final Name name = this.name.weft$name(event, this.script);
        if (name == null || !name.list || !SkriptPatches.NAMES.on()) {
            return null;
        }
        final boolean local = this.local;
        // the number before the values: who gets the same one later knows that they are the same
        final Object of = local ? Variables.weft$localsOf(event) : Variables.weft$changes(name);
        final int writes = of == null ? 0 : Variables.weft$writes(of, name.stripe);
        // changes that wait for the lock are not in the tree, but Skript finds them
        final boolean known = of != null && (local || !Changes.waiting) && Variables.weft$treeSaysAll(local, of);
        final Object raw = Variables.weft$get(name, event, local);
        if (raw == null) {
            return Collections.emptyIterator();
        }
        final Map<String, Object> entries = (Map<String, Object>) raw;
        final String[] keys = new String[entries.size()];
        final Object[] values = new Object[keys.length];
        int found = 0;
        for (final Map.Entry<String, Object> entry : entries.entrySet()) {
            final Object value = entry.getValue();
            // "*" is not a name but the list once more
            keys[found] = "*".equals(entry.getKey()) ? null : entry.getKey();
            values[found++] = value instanceof final Map<?, ?> below ? below.get(null) : value;
        }
        final String start = name.shown.substring(0, name.shown.length() - 1);
        final int stripe = name.stripe;
        final LoopValues all = new LoopValues(keys, known ? values : null,
            () -> (!local || Variables.weft$localsOf(event) == of) && Variables.weft$writes(of, stripe) == writes,
            key -> Variables.getVariable(start + key, event, local),
            (key, value) -> weft$pair(start, local, event, key, value));
        if (Weft.VERIFY) {
            this.weft$verify(all, event);
        }
        return all;
    }

    @Add
    private static Object weft$pair(final String start, final boolean local, final Event event, final String key, final Object value) {
        if (Weft.VERIFY) {
            final Object own = Variables.getVariable(start + key, event, local);
            Verify.check("skript.loop", own == value, () -> start + key + ": " + value + ", Skript has " + own);
        }
        final Object now = value instanceof Player ? convertIfOldPlayer(start + key, local, event, value) : value;
        return now == null ? null : new KeyedValue<>(key, now);
    }

    /** At the start Skript has to have the same names. */
    @Add
    private void weft$verify(final LoopValues all, final Event event) {
        final List<Object> own = new ArrayList<>();
        this.keyedIterator(event).forEachRemaining(pair -> own.add(pair.key()));
        final List<String> keys = all.keysOfNow();
        Verify.check("skript.loop", own.equals(keys), () -> this.name + ": " + keys + ", Skript has " + own);
    }
}
