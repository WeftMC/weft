package weft.skript.line;

import java.util.List;

/** 2.11.1: a calculation keeps the operation that it found first. */
class Line2111 extends Line211 {

    Line2111() {
        this("2.11", "2.11.1");
    }

    Line2111(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2111/", "weft/skript/code211/", "weft/skript/code212/", "weft/skript/code2131/", "weft/skript/code213/", COMMON);
    }

    @Override
    public boolean keepsOperation() {
        return true;
    }
}
