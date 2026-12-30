package weft.skript.code215.org.skriptlang.skript.bukkit.text.elements.effects;

import java.time.Duration;
import java.time.temporal.TemporalAmount;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.SkriptPatches;
import weft.skript.code.ch.njol.skript.lang.Expression;
import weft.skript.code.ch.njol.skript.util.Timespan;
import weft.skript.effect.Audiences;

public class EffSendTitle {

    private Expression<? extends Component> title;
    private Expression<? extends Component> subtitle;
    private Expression<Audience> audiences;
    private Expression<Timespan> fadeIn;
    private Expression<Timespan> stay;
    private Expression<Timespan> fadeOut;

    private native void weft$execute(Event event);

    /** All units of a timespan together, which is what the JDK makes of it. */
    @Add
    private static Duration weft$duration(final Timespan time) {
        return Duration.from((TemporalAmount) (Object) time);
    }

    /** Null: the time is written there, but there is none. */
    @Add
    private static Duration weft$time(final Expression<Timespan> time, final Duration otherwise, final Event event) {
        if (time == null) {
            return otherwise;
        }
        final Timespan span = time.getSingle(event);
        return span == null ? null : weft$duration(span);
    }

    @Replace
    protected void execute(final Event event) {
        if (!SkriptPatches.SEND.on()) {
            this.weft$execute(event);
            return;
        }
        final Component title = this.title == null ? null : this.title.getSingle(event);
        if (title == null && this.title != null) {
            return;
        }
        final Component subtitle = this.subtitle == null ? null : this.subtitle.getSingle(event);
        if (subtitle == null && this.subtitle != null) {
            return;
        }
        final Duration stay = weft$time(this.stay, Title.DEFAULT_TIMES.stay(), event);
        if (stay == null) {
            return;
        }
        final Duration fadeIn = weft$time(this.fadeIn, Title.DEFAULT_TIMES.fadeIn(), event);
        if (fadeIn == null) {
            return;
        }
        final Duration fadeOut = weft$time(this.fadeOut, Title.DEFAULT_TIMES.fadeOut(), event);
        if (fadeOut == null) {
            return;
        }
        final Object[] receivers = this.audiences.getArray(event);
        if (this.stay != null || this.fadeIn != null || this.fadeOut != null) {
            Audiences.times(receivers, Title.Times.times(fadeIn, stay, fadeOut));
        }
        if (subtitle != null) {
            Audiences.send(receivers, subtitle, Audiences.Place.SUBTITLE);
        }
        if (title != null) {
            Audiences.send(receivers, title, Audiences.Place.TITLE);
        }
    }
}
