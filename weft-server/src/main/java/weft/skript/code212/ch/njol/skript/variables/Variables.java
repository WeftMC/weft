package weft.skript.code212.ch.njol.skript.variables;

import java.util.Queue;
import java.util.concurrent.locks.ReadWriteLock;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.skript.Changes;
import weft.skript.Name;
import weft.skript.code.ch.njol.skript.registrations.Classes;

/** Changes that waited for the lock are made after the new one. */
public abstract class Variables {

    static ReadWriteLock variablesLock;
    static VariablesMap variables;
    static Queue<?> changeQueue;

    public static native void setVariable(String name, Object value, Event event, boolean local);

    private static native void saveVariableChange(String name, Object value);

    private static native void processChangeQueue();

    private static native void queueVariableChange(String name, Object value);

    private static native VariablesMap weft$locals(Event event);

    private static native boolean weft$isSame(Name name, Object value);

    private static native boolean weft$happens(String name, Object value);

    /** {@link #setVariable(String, Object, Event, boolean)} for a finished name. */
    @Add
    public static void weft$set(final Name name, final Object value, final Event event, final boolean local) {
        if (value != null && !Classes.weft$asIs(value.getClass())) {
            setVariable(name.shown, value, event, local);
        } else if (local) {
            weft$locals(event).weft$put(name.low, name.star, name.exact, name.parts, value);
        } else if (!Changes.waiting && weft$isSame(name, value)) {
            // else Skript would make those that wait
            return;
        } else if (weft$happens(name.shown, value) && variablesLock.writeLock().tryLock()) {
            try {
                variables.weft$setGlobal(name, value);
                saveVariableChange(name.low, value);
                // after the new one, as this version of Skript does it
                if (!changeQueue.isEmpty()) {
                    processChangeQueue();
                }
            } finally {
                variablesLock.writeLock().unlock();
            }
        } else {
            queueVariableChange(name.low, value);
        }
    }
}
