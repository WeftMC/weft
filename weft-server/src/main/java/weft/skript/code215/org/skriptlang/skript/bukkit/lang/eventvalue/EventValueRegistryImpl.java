package weft.skript.code215.org.skriptlang.skript.bukkit.lang.eventvalue;

import weft.compat.ClassTemplate.Replace;
import weft.skript.compile.LastValue;

/** Says when what gives the value of an event may be something else. */
final class EventValueRegistryImpl {

    private native void weft$register(EventValue<?, ?> value);
    private native boolean weft$unregister(EventValue<?, ?> value);

    @Replace
    public void register(final EventValue<?, ?> value) {
        this.weft$register(value);
        LastValue.changed();
    }

    @Replace
    public boolean unregister(final EventValue<?, ?> value) {
        final boolean there = this.weft$unregister(value);
        LastValue.changed();
        return there;
    }
}
