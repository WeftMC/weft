package weft.skript.code211.ch.njol.skript.lang;

import java.util.Map;
import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.lang.TriggerSection;

public class Trigger extends TriggerSection {

    static native Object weft$typed(Object value, Class<?>[] types);

    @Add
    static Object weft$looped(final Object value, final boolean index) {
        if (value == null) {
            return null;
        }
        final Map.Entry<?, ?> pair = (Map.Entry<?, ?>) value;
        return index ? pair.getKey() : pair.getValue();
    }

    /** What "otherwise" and "if ... else" make of the value that they chose. */
    @Add
    static Object weft$chosen(final Object value, final Class<?>[] types) {
        try {
            return weft$typed(value, types);
        } catch (final ClassCastException e) {
            return null;
        }
    }
}
