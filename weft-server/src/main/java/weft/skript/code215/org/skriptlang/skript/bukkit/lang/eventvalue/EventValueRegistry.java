package weft.skript.code215.org.skriptlang.skript.bukkit.lang.eventvalue;

import java.util.Optional;
import org.bukkit.event.Event;

public interface EventValueRegistry {

    final class Resolution<E extends Event, V> {

        public native Optional<EventValue<E, V>> anyOptional();
    }
}
