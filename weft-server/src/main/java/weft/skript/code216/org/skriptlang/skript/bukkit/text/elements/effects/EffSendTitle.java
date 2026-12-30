package weft.skript.code216.org.skriptlang.skript.bukkit.text.elements.effects;

import java.time.Duration;
import weft.compat.ClassTemplate.Add;
import weft.skript.code216.ch.njol.skript.util.Timespan;

public class EffSendTitle {

    /** Since 2.16.0 it is asked for its length. */
    @Add
    private static Duration weft$duration(final Timespan time) {
        return time.getDuration();
    }
}
