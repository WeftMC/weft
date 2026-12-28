package weft.skript.code213.ch.njol.skript.lang.function;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.code.ch.njol.skript.lang.function.Functions;
import weft.skript.compile.Still;

public class FunctionReference<T> {

    private Signature<? extends T> signature;
    private Function<? extends T> function;

    private native Function<?> getRegisteredFunction();

    private native boolean weft$validateFunction(boolean first);

    /** This is where the function goes that was found before. */
    @Replace
    public boolean validateFunction(final boolean first) {
        final boolean valid = this.weft$validateFunction(first);
        Still.forget();
        return valid;
    }

    /** The function that a call would find, looked for if there was no call yet. Null without a message if the script had an error. */
    @Add
    @SuppressWarnings("unchecked")
    public Object weft$find() {
        if (this.function == null && this.signature != null) {
            this.function = (Function<? extends T>) this.getRegisteredFunction();
        }
        return this.function;
    }

    /** Whether somebody wants to hear of every call, or a call is left out when an argument has no value. */
    @Add
    public static boolean weft$asked() {
        return Functions.callFunctionEvents || !Function.executeWithNulls;
    }

    /** Whether the function that is called is still this one, and nobody wants to hear of the call. */
    @Add
    public boolean weft$is(final Object known) {
        return this.function == known && !weft$asked();
    }
}
