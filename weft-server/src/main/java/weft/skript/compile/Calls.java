package weft.skript.compile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/** What a call of a function in a script has: its function and its arguments. Up to 2.13 these are in an array, later in a map by the names of the parameters, see {@link Line#argumentsByPlace}. */
final class Calls {

    private Calls() {
    }

    /** The function, null as long as nobody has looked for it. */
    static Object known(final Object reference) {
        return Tree.get(reference, "cachedFunction");
    }

    /** Looks for the function in the way of Skript, which keeps it. Null if there is none. Only by the server thread. */
    static Object find(final Object reference) {
        return Tree.call(reference, Releases.now().argumentsByPlace() ? "weft$find" : "function");
    }

    /** The expressions that are given, null if that is not known yet. */
    static List<Object> all(final Object reference) {
        final Object arguments = Tree.get(reference, "cachedArguments");
        if (arguments == null) {
            return null;
        }
        if (Releases.now().argumentsByPlace()) {
            return Arrays.asList((Object[]) arguments);
        }
        final List<Object> out = new ArrayList<>();
        for (final Object argument : ((Map<?, ?>) arguments).values()) {
            out.add(Tree.get(argument, "expression"));
        }
        return out;
    }

    /** The expression for each of these parameters, null for one that is not given. Null if it is not known yet, or if there is an argument that belongs to none of them. */
    static Object[] given(final Object reference, final Object[] wanted) {
        final Object arguments = Tree.get(reference, "cachedArguments");
        if (arguments == null) {
            return null;
        }
        if (Releases.now().argumentsByPlace()) {
            final Object[] all = (Object[]) arguments;
            return all.length > wanted.length ? null : Arrays.copyOf(all, wanted.length);
        }
        final Map<?, ?> byName = (Map<?, ?>) arguments;
        final Object[] out = new Object[wanted.length];
        int found = 0;
        for (int i = 0; i < wanted.length; ++i) {
            final Object argument = byName.get(Tree.call(wanted[i], "name"));
            if (argument != null) {
                ++found;
                out[i] = Tree.get(argument, "expression");
            }
        }
        return found == byName.size() ? out : null;
    }
}
