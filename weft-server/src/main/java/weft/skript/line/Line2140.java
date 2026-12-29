package weft.skript.line;

import java.util.List;

/** 2.14.0: a call of a function never forgets which function it has found. */
final class Line2140 extends Line214 {

    Line2140() {
        super("2.14", "2.14.0");
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2140/", COMMON);
    }
}
