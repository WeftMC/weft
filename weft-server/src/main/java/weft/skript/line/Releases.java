package weft.skript.line;

import java.util.List;

/** All lines of releases of Skript that run on this version of Minecraft. */
public final class Releases {

    /**
     * No release of Skript names Minecraft 26.4.1 as supported yet. 2.16.2, 2.17.1 and 2.17.2 start on it when the aliases leave out what 26.4.1 names in another way, see docs/compatibility.md. {@link Line215} is here because the
     * others are written on top of it. The one for the last release first: it is taken for one that nobody has read.
     */
    private static final List<Line> ALL = List.of(new Line217(), new Line2171(), new Line216());

    /** That of the Skript which the server has loaded. Set before the first of its classes is there; until then that of the last release. */
    private static volatile Line now = of("2.17.2");

    private Releases() {
    }

    public static List<Line> all() {
        return ALL;
    }

    /** The one that names the release, else the one for its first two numbers; null if there is none. */
    public static Line of(final String release) {
        for (final Line line : ALL) {
            if (line.names(release)) {
                return line;
            }
        }
        for (final Line line : ALL) {
            if (line.has(release)) {
                return line;
            }
        }
        return null;
    }

    public static Line now() {
        return now;
    }

    public static void set(final Line line) {
        now = line;
    }
}
