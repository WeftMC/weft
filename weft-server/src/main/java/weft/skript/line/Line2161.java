package weft.skript.line;

import java.util.Set;
import weft.Switch;

/** 2.16.1: a thread of its own loads the aliases, as in all older ones. */
class Line2161 extends Line216 {

    /** Those of a line where another thread loads the aliases. */
    private static final Line215 BEFORE = new Line215();

    Line2161() {
        this("2.16", "2.16.1");
    }

    Line2161(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public Set<String> leavesOut() {
        return BEFORE.leavesOut();
    }

    @Override
    public Set<Switch> idle() {
        return Set.of();
    }

    @Override
    public Set<String> forStart() {
        return BEFORE.forStart();
    }
}
