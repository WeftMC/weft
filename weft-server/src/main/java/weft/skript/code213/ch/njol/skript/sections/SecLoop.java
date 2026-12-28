package weft.skript.code213.ch.njol.skript.sections;

import java.util.Iterator;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.skript.code.ch.njol.skript.lang.LoopSection;
import weft.skript.code213.ch.njol.skript.lang.Expression;
import weft.skript.code213.ch.njol.skript.lang.KeyProviderExpression;
import weft.skript.code213.ch.njol.skript.lang.Variable;
import weft.skript.compile.LoopRun;

/** What has names for its values is of another class. */
public class SecLoop extends LoopSection {

    protected Expression<?> expression;
    protected boolean keyed;

    public LoopRun weft$run;

    /** Null if there is nothing to loop. */
    @Add
    public LoopRun weft$start(final Event event) {
        Iterator<?> values = this.keyed && this.expression instanceof final Variable<?> variable ? variable.weft$values(event) : null;
        if (values == null) {
            values = this.keyed ? ((KeyProviderExpression<?>) this.expression).keyedIterator(event) : this.expression.iterator(event);
        }
        if (values == null || !values.hasNext()) {
            return null;
        }
        final LoopRun run = new LoopRun(event, this.weft$run, values);
        this.weft$run = run;
        return run;
    }
}
