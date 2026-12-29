package weft.skript.code2172.ch.njol.skript.variables;

import java.util.TreeMap;
import weft.compat.ClassTemplate.Add;

/**
 * A value that is taken out leaves its number behind: the list, which counts its numbers since 2.16, does not hear of it, and what is added next comes after the last one instead of into the gap.
 * Skript's own method does that, so it takes values out here.
 */
final class VariablesMap {

    TreeMap<String, Object> treeMap;
    volatile boolean weft$apart;

    private native void weft$setVariable(String name, Object value);

    private native void weft$fillTree();

    private native void weft$changed(String[] parts);

    private native void weft$removed(String[] parts, int depth);

    private native void weft$write(String name, boolean star, boolean exact, String[] parts, Object value);

    private native void weft$wrote(String[] parts);

    @Add
    void weft$put(final String name, final boolean star, final boolean exact, final String[] parts, final Object value) {
        if (value == null && !star && parts.length > 1 && this.weft$isOne(parts)) {
            if (!exact) {
                this.weft$apart = true;
                this.weft$changed(parts);
            }
            this.weft$removed(parts, parts.length - 1);
            this.weft$setVariable(name, null);
            this.weft$removed(parts, parts.length - 1);
        } else {
            this.weft$write(name, star, exact, parts, value);
        }
        this.weft$wrote(parts);
    }

    /** Whether there is a value in a list, and no list below it. */
    @Add
    private boolean weft$isOne(final String[] parts) {
        this.weft$fillTree();
        Object found = this.treeMap;
        for (final String part : parts) {
            if (!(found instanceof final TreeMap<?, ?> tree)) {
                return false;
            }
            found = tree.get(part);
        }
        return found != null && !(found instanceof TreeMap);
    }
}
