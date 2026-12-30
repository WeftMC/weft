package weft.skript.code215.ch.njol.skript.expressions.base;

import org.bukkit.event.Event;
import weft.Verify;
import weft.Weft;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Leave;
import weft.skript.code215.org.skriptlang.skript.bukkit.lang.eventvalue.EventValue;
import weft.skript.code215.org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistry;
import weft.skript.compile.LastValue;

@Leave
public class EventValueExpression<T> {

    private String identifier;

    private native <E extends Event> Class<E> getParseTimeEventClass(E event);
    private native <E extends Event> EventValueRegistry.Resolution<E, ? extends T> resolve(Class<E> event);

    /** The class of the last event and what gives its value. All in one object, so they always belong together. */
    @Add
    private LastValue weft$last;

    /** What getValue gives. */
    @Add
    @SuppressWarnings("unchecked")
    public Object weft$value(final Event event) {
        final LastValue last = this.weft$last;
        if (last != null && last.fits(event)) {
            if (Weft.VERIFY && this.identifier == null) {
                Verify.check("skript.values", this.weft$find(event) == last.value(), () -> this + " of " + event.getEventName());
            }
            return ((EventValue<Event, Object>) last.value()).get(event);
        }
        final int state = LastValue.state();
        final EventValue<Event, Object> value = this.weft$find(event);
        if (value == null) {
            return null;
        }
        this.weft$last = new LastValue(event.getClass(), state, value);
        return value.get(event);
    }

    @Add
    @SuppressWarnings("unchecked")
    private EventValue<Event, Object> weft$find(final Event event) {
        final Class<Event> type = this.getParseTimeEventClass(event);
        return type == null ? null : (EventValue<Event, Object>) this.resolve(type).anyOptional().orElse(null);
    }
}
