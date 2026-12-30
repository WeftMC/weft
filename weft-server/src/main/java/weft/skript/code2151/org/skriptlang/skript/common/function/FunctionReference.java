package weft.skript.code2151.org.skriptlang.skript.common.function;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.code.ch.njol.skript.lang.function.Functions;
import weft.skript.code.org.skriptlang.skript.common.function.Function;
import weft.skript.compile.Still;

public final class FunctionReference<T> {

    private boolean unloaded;
    private Function<T> cachedFunction;

    private native void weft$invalidateCache();

    @Replace
    public void invalidateCache() {
        this.weft$invalidateCache();
        Still.forget();
    }

    /** Whether the function that is called is still this one, and nobody wants to hear of the call. One whose script is gone is called until there is another, which is looked for each time. */
    @Add
    public boolean weft$is(final Object known) {
        return this.cachedFunction == known && !this.unloaded && !Functions.callFunctionEvents;
    }
}
