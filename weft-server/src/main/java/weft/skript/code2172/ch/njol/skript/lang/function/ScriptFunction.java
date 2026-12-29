package weft.skript.code2172.ch.njol.skript.lang.function;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Leave;
import weft.skript.code.ch.njol.skript.lang.function.Function;

/** What a function returns is in one object for each thread, which Skript itself only empties and never takes out of the thread's table. */
public class ScriptFunction<T> extends Function<T> {

    private ThreadLocal<ReturnState<T>> returnState;

    @Leave
    public native boolean resetReturnValue();

    /** The single value that Skript's own way has left, or null. */
    @Add
    public Object weft$returned() {
        final T[] values = this.returnState.get().values;
        this.resetReturnValue();
        return values == null || values.length == 0 ? null : values[0];
    }

    private static final class ReturnState<T> {
        T[] values;
    }
}
