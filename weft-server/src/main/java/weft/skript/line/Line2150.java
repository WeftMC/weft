package weft.skript.line;

import java.util.List;

/** 2.15.0: a call of a function is still that of 2.14.3, which forgets the function and hands over the very same objects. */
final class Line2150 extends Line2152 {

    Line2150() {
        super("2.15", "2.15.0");
    }

    @Override
    public List<String> folders() {
        return List.of(OWN, COMMON);
    }

    @Override
    public boolean clonesArguments() {
        return false;
    }
}
