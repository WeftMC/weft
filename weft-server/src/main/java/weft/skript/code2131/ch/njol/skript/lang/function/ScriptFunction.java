package weft.skript.code2131.ch.njol.skript.lang.function;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Leave;
import weft.skript.code.ch.njol.skript.lang.function.Function;

/** The value that a function returns is in a plain field. */
public class ScriptFunction<T> extends Function<T> {

    private T[] returnValues;

    @Leave
    public native boolean resetReturnValue();

    /** The single value that Skript's own way has left, or null. */
    @Add
    public Object weft$returned() {
        final T[] values = this.returnValues;
        this.resetReturnValue();
        return values == null || values.length == 0 ? null : values[0];
    }
}
