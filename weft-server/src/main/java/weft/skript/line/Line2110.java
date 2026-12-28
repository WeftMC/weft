package weft.skript.line;

import java.util.List;

/** 2.11.0: a broadcast makes its text twice, once for the event and once to send it. */
class Line2110 extends Line2111 {

    Line2110() {
        this("2.11", "2.11.0");
    }

    Line2110(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2110/", "weft/skript/code2111/", "weft/skript/code211/", "weft/skript/code212/", "weft/skript/code2131/", "weft/skript/code213/", COMMON);
    }
}
