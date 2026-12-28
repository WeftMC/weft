package weft.skript.compile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import weft.compat.ClassSum;

/** Classes of addons that somebody has read. They are known by their sums, like those of Skript. */
final class Addons {

    private static final String FASTBOARD = "com.shanebeestudios.skbee.elements.fastboard.expressions.ExprFastBoard";
    private static final String SCOREBOARD = "com.shanebeestudios.skbee.elements.scoreboard.expressions.ExprScoreboard";
    private static final String API = "com.shanebeestudios.skbee.api.";

    /**
     * All of SkBee 3.11.3, which goes back to Skript 2.10, of 3.12.3, the last one before those that need Java 21, and of 3.16.1. What is
     * used here is the same in all of them.
     */
    private static final Map<String, Set<String>> READ = Map.of(
        SCOREBOARD + "Line", Set.of("7347c5fb1d396379"),
        SCOREBOARD + "Title", Set.of("2b1f9ef53d5c602d"),
        FASTBOARD + "Line", Set.of("63031cd61e4aa4de", "2fb4f7f74e370007", "594f5a272523ae12"),
        FASTBOARD + "Title", Set.of("bd20e4cde3c49e27", "aeaed3996ff550e0"),
        API + "fastboard.FastBoardManager", Set.of("2188ddfaf472e1ba", "dbd7b65bd30e3781"),
        API + "fastboard.FastBoardBase", Set.of("0ec148682ebdae3a", "5d194175c6517977"),
        API + "fastboard.FastBoardAdventure", Set.of("a6f1351886bb4fe1", "18e1cf73b9954915"),
        API + "wrapper.ComponentWrapper", Set.of("3ad77c9d26414e58", "c4d523f402a5bf7b", "2291d16bfeda8137"));

    private static final ClassValue<Boolean> KNOWN = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            final Set<String> sums = READ.get(type.getName());
            if (sums == null || type.getClassLoader() == null) {
                return false;
            }
            try (final InputStream in = type.getClassLoader().getResourceAsStream(type.getName().replace('.', '/') + ".class")) {
                return in != null && sums.contains(ClassSum.of(in.readAllBytes()));
            } catch (final IOException e) {
                return false;
            }
        }
    };

    private Addons() {
    }

    static boolean isRead(final Class<?> type) {
        return KNOWN.get(type);
    }

    /** Whether an expression asks for the parts that it is written with, and for no local variable besides. */
    static boolean asksOnlyItsParts(final Class<?> type) {
        return (type.getName().startsWith(FASTBOARD) || type.getName().startsWith(SCOREBOARD)) && isRead(type);
    }
}
