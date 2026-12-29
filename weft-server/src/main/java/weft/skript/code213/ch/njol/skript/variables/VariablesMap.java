package weft.skript.code213.ch.njol.skript.variables;

import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.Name;
import weft.skript.Names;
import weft.skript.SkriptPatches;

/** Counts what is written, for {@link weft.skript.LoopValues}. */
final class VariablesMap {

    /** Goes up with every write. Only asked for local variables, which one thread has. */
    @Add
    int weft$writes;
    volatile boolean weft$apart;

    private native void weft$setVariable(String name, Object value);

    private native void weft$fillTree();

    private native void weft$changed(String[] parts);

    private native void weft$write(String name, boolean star, boolean exact, String[] parts, Object value);

    private native void weft$wrote(String[] parts);

    native void weft$setGlobal(Name name, Object value);

    @Replace
    void setVariable(final String name, final Object value) {
        if (!SkriptPatches.NAMES.on()) {
            final String[] parts = Names.split(name);
            this.weft$fillTree();
            ++this.weft$writes;
            this.weft$apart |= !Names.exact(name, parts);
            this.weft$changed(parts);
            this.weft$setVariable(name, value);
            this.weft$changed(parts);
            return;
        }
        final String[] parts = Names.split(name);
        this.weft$put(name, name.endsWith("*"), Names.exact(name, parts), parts, value);
    }

    /** What Skript's own setVariable does, with the name in its parts already. */
    @Add
    void weft$put(final String name, final boolean star, final boolean exact, final String[] parts, final Object value) {
        this.weft$write(name, star, exact, parts, value);
        ++this.weft$writes;
        this.weft$wrote(parts);
    }
}
