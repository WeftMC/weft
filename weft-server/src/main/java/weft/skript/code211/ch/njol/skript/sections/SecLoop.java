package weft.skript.code211.ch.njol.skript.sections;

import java.util.Iterator;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.lang.LoopSection;
import weft.skript.code211.ch.njol.skript.lang.Variable;
import weft.skript.code213.ch.njol.skript.lang.Expression;
import weft.skript.compile.LoopRun;

public class SecLoop extends LoopSection {

    protected Expression<?> expression;
    /** The value that somebody has asked for already. It stays when the loop is left, and the next run begins with it. */
    private Object nextValue;

    public LoopRun weft$run;

    /** Null if there is nothing to loop. */
    @Add
    public LoopRun weft$start(final Event event) {
        final Iterator<?> values;
        if ((Object) this.expression instanceof final Variable<?> variable) {
            final Iterator<?> known = variable.weft$values(event);
            values = known == null ? variable.variablesIterator(event) : known;
        } else {
            values = this.expression.iterator(event);
        }
        if (values == null || !values.hasNext()) {
            return null;
        }
        final LoopRun run = new LoopRun(event, this.weft$run, values);
        run.ahead = this.nextValue;
        this.nextValue = null;
        this.weft$run = run;
        return run;
    }

    @Add
    public void weft$end(final LoopRun run) {
        this.weft$run = run.outer;
        if (run.ahead != null) {
            this.nextValue = run.ahead;
        }
    }
}
