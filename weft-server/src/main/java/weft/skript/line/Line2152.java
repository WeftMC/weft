package weft.skript.line;

import java.util.List;

/** 2.15.1 and 2.15.2: a call of a function whose script was loaded again only looks for the function again, not for how it is written. */
class Line2152 extends Line215 {

    Line2152() {
        this("2.15", "2.15.1", "2.15.2");
    }

    Line2152(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2151/", OWN, COMMON);
    }
}
