package weft.skript.line;

import java.util.List;

/** 2.13.0 and 2.13.1: a function keeps the value that it returns in a plain field. */
final class Line2131 extends Line213 {

    Line2131() {
        super("2.13", "2.13.0", "2.13.1");
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2131/", "weft/skript/code213/", COMMON);
    }
}
