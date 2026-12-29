package weft.skript.line;

import java.util.List;
import java.util.Set;
import weft.Switch;
import weft.skript.SkriptPatches;

/** 2.17.0 and 2.17.1: loops, the values that functions return and the reading of texts are as in 2.16.2, and the closest type of an entity is looked up each time. */
final class Line2171 extends Line217 {

    Line2171() {
        super("2.17", "2.17.0", "2.17.1");
    }

    @Override
    public List<String> folders() {
        return List.of("weft/skript/code2171/", "weft/skript/code217/", "weft/skript/code2161/", "weft/skript/code216/", "weft/skript/code2153/", OWN, COMMON);
    }

    @Override
    public Set<Switch> idle() {
        return Set.of(SkriptPatches.START);
    }
}
