package weft.skript.line;

/** 2.10.2: like 2.11.0, but the UUID of something is a text. It has no replacements of its own, those of {@code weft.skript.code2110} hold. */
class Line210 extends Line2110 {

    Line210() {
        this("2.10", "2.10.2");
    }

    Line210(final String name, final String... releases) {
        super(name, releases);
    }

    @Override
    public boolean idIsText() {
        return true;
    }
}
