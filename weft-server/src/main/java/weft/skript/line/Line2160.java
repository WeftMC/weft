package weft.skript.line;

import java.util.List;

/** 2.16.0: a loop keeps the value that was asked for in advance as before, one for all events. */
final class Line2160 extends Line2161 {

    Line2160() {
        super("2.16", "2.16.0");
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code216/", "weft/skript/code2153/", OWN, COMMON);
    }
}
