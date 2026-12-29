package weft.skript.code2153.org.skriptlang.skript.common.function;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Leave;
import weft.compat.ClassTemplate.Replace;
import weft.skript.code.ch.njol.skript.lang.function.Functions;
import weft.skript.code.org.skriptlang.skript.common.function.Function;
import weft.skript.compile.Still;

@Leave
public final class FunctionReference<T> {

    private boolean validSignature;
    private Function<T> cachedFunction;

    private native void weft$invalidate();

    @Replace
    public void invalidate() {
        this.weft$invalidate();
        Still.forget();
    }

    /**
     * Whether the function that is called is still this one, and nobody wants to hear of the call. One whose script is gone is called until there is another, which is looked for each time and
     * may be written in another way.
     */
    @Add
    public boolean weft$is(final Object known) {
        return this.cachedFunction == known && this.validSignature && !Functions.callFunctionEvents;
    }
}
