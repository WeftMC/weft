package weft.skript.compile;

import java.util.ArrayList;
import java.util.List;
import weft.skript.line.Releases;

/** Which sections "stop", "continue" and "return" end, and what comes after that. */
final class Exits {

    private Exits() {
    }

    /** In the order in which Skript ends them. */
    static List<?> of(final Object item) {
        final String name = item.getClass().getSimpleName();
        if (!Releases.now().leavesByParents() || name.equals("EffContinue")) {
            return (List<?>) Tree.get(item, "sectionsToExit");
        }
        final List<Object> found = new ArrayList<>();
        if (name.equals("EffExit")) {
            walk(item, found);
            return found;
        }
        final Object handler = Tree.get(item, "handler");
        Object at = Tree.call(item, "getParent");
        while (at != null && at != handler) {
            if (isEnded(at)) {
                found.add(at);
            }
            at = Tree.call(at, "getParent");
        }
        if (isEnded(handler)) {
            found.add(handler);
        }
        return found;
    }

    /** The section that "stop" is about, null if it is the whole trigger. */
    static Object outer(final Object item) {
        return Releases.now().leavesByParents() ? walk(item, new ArrayList<>()) : Tree.get(item, "outerSection");
    }

    /** What comes after "return", null for the end. */
    static Object afterReturn(final Object item) {
        return Releases.now().leavesByParents() ? null : Tree.call(Tree.get(item, "handler"), "getNext");
    }

    private static boolean isEnded(final Object section) {
        return Tree.implementsInterface(section.getClass(), "ch.njol.skript.lang.SectionExitHandler");
    }

    private static Object walk(final Object item, final List<Object> ended) {
        // 0 is every section, 1 the loops, 2 the conditional ones
        final int type = (Integer) Tree.get(item, "type");
        Object at = item;
        for (int left = (Integer) Tree.get(item, "breakLevels"); left > 0;) {
            at = Tree.call(at, "getParent");
            if (at == null) {
                return null;
            }
            if (isEnded(at)) {
                ended.add(at);
            }
            if (type == 0 || type == 2 && Tree.extendsClass(at.getClass(), "ch.njol.skript.sections.SecConditional") || type == 1 && Tree.extendsClass(at.getClass(), "ch.njol.skript.lang.LoopSection")) {
                --left;
            }
        }
        return at;
    }
}
