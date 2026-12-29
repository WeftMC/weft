package weft.skript.line;

import java.util.List;

/** 2.10.0 and 2.10.1: an entity is of the first type in the list that fits, not of the closest one. */
class Line2101 extends Line210 {

    Line2101() {
        super("2.10", "2.10.0", "2.10.1");
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2101/", "weft/skript/code2110/", "weft/skript/code2111/", "weft/skript/code211/", "weft/skript/code212/", "weft/skript/code2131/", "weft/skript/code213/", COMMON);
    }
}
