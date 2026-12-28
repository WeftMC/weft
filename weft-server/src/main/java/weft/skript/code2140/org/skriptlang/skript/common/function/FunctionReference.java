package weft.skript.code2140.org.skriptlang.skript.common.function;

import weft.compat.ClassTemplate.Leave;

/** Keeps the function that it has found for good: one that a script defines anew is not called by the lines that have called the old one. Nothing to hear of. */
public final class FunctionReference<T> {

    @Leave
    public native void invalidateCache();
}
