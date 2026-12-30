package weft.skript.code215.org.skriptlang.skript.bukkit.lang.eventvalue;

import org.bukkit.event.Event;

public interface EventValue<E extends Event, V> {

    V get(E event);
}
