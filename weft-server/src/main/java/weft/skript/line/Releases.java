package weft.skript.line;

import java.util.List;

/** All lines of releases of Skript that run on this version of Minecraft. */
public final class Releases {

    /**
     * Skript up to 2.14 does not start on Minecraft 26.2, so its lines are only in the versions of Weft for older ones.
     * Oldest first. Of those with the same two numbers that for the last release first: it is taken for one that nobody has read.
     */
    private static final List<Line> ALL = List.of(new Line215(), new Line2152(), new Line2150(), new Line216(), new Line2161(), new Line2160(), new Line217(), new Line2171());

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
