package weft.skript.code212.ch.njol.skript.variables;

import weft.skript.Name;

/** Only named here, its methods come from {@link weft.skript.code213} and {@link weft.skript.code}. */
final class VariablesMap {

    native void weft$setGlobal(Name name, Object value);

    native void weft$put(String name, boolean star, boolean exact, String[] parts, Object value);
}
