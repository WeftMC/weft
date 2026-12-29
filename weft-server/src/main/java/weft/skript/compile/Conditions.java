package weft.skript.compile;

import java.util.List;
import weft.skript.line.Releases;

/** What a conditional section looks at, if it is more than one condition and this line of Skript has no class for that. */
record Conditions(Object[] all, boolean any) {

    /** One condition or all of them together, null for "else" and "then". */
    static Object of(final Object section) {
        if (!Releases.now().listsConditions()) {
            return Tree.get(section, "conditional");
        }
        final Object[] all = ((List<?>) Tree.get(section, "conditions")).toArray();
        return all.length == 0 ? null : all.length == 1 ? all[0] : new Conditions(all, Tree.is(section, "ifAny"));
    }

    /** Each by itself, to look at what they use. */
    static List<Object> each(final Object section) {
        final Object found = of(section);
        return found == null ? List.of() : found instanceof final Conditions several ? List.of(several.all) : List.of(found);
    }
}
