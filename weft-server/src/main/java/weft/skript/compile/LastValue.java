package weft.skript.compile;

import org.bukkit.event.Event;

/**
 * What gave the value of an event to an expression like "player" the last time. Since 2.15 Skript looks for it in a registry each time.
 *
 * @param event the class of that event
 * @param since how often the registry had changed before
 * @param value an EventValue of Skript
 */
public record LastValue(Class<?> event, int since, Object value) {

    private static volatile int changes;

    /** Something was added to the registry or taken out of it. */
    public static synchronized void changed() {
        ++changes;
    }

    /** To be asked for before the registry is. */
    public static int state() {
        return changes;
    }

    /** Whether the registry would give the same for this event. */
    public boolean fits(final Event event) {
        return this.event == event.getClass() && this.since == changes;
    }
}
