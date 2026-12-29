package weft.skript.code211.ch.njol.skript.lang.function;

import weft.compat.ClassTemplate.Add;
import weft.skript.code213.ch.njol.skript.lang.function.Function;
import weft.skript.code213.ch.njol.skript.lang.function.Signature;

public class FunctionReference<T> {

    final String functionName = null;
    public final String script = null;
    private Signature<? extends T> signature;
    private Function<? extends T> function;

    /** The function that a call would find, looked for if there was no call yet. Null without a message if the script had an error. */
    @Add
    @SuppressWarnings("unchecked")
    public Object weft$find() {
        if (this.function == null && this.signature != null) {
            this.function = (Function<? extends T>) Functions.getFunction(this.functionName, this.script);
        }
        return this.function;
    }
}
