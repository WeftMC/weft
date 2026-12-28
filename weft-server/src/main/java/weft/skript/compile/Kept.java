package weft.skript.compile;

import weft.skript.line.Line;
import weft.skript.line.Releases;

/** What a calculation with values of any type stays with in an older Skript, see {@link Line#keepsOperation}. It belongs to the calculation, which writes it. */
public final class Kept {

    /** Null if it has found nothing yet. */
    public volatile Object operation;
    /** Whether one of its values was no number so far. As long as that is not so, it does the same for the same numbers. */
    public volatile boolean others;

    /** Null if the script says what is calculated, or if it is looked for each time. */
    static Kept of(final Object chain) {
        return Releases.now().keepsOperation() && Writer.operation(chain) == null ? (Kept) Tree.call(chain, "weft$kept") : null;
    }

    static boolean others(final Kept[] all) {
        for (final Kept one : all) {
            if (one.others) {
                return true;
            }
        }
        return false;
    }
}
