package weft.skript.line;

/** 2.14.1 to 2.14.3. The common replacements and the compiler were written against the last one, and what the first one does differently is not in what they touch. */
class Line214 extends Line {

    Line214() {
        this("2.14", "2.14.1", "2.14.2", "2.14.3");
    }

    Line214(final String name, final String... releases) {
        super(name, releases);
    }
}
