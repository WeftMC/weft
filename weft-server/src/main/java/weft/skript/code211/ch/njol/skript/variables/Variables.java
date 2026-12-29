package weft.skript.code211.ch.njol.skript.variables;

import java.util.concurrent.BlockingQueue;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;

public class Variables {

    static BlockingQueue<SerializedVariable> saveQueue;

    private static native void weft$saveVariableChange(String name, Object value);

    private static native Object weft$later(Object value);

    /** Saves those whose name begins with "-" as well. */
    @Replace
    private static void saveVariableChange(final String name, final Object value) {
        final Object later = value == null || !SkriptPatches.SAVE.on() ? null : weft$later(value);
        if (later == null) {
            weft$saveVariableChange(name, value);
            return;
        }
        final SerializedVariable variable = new SerializedVariable(name, null);
        variable.weft$raw = later;
        saveQueue.add(variable);
    }
}
