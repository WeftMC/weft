package weft.skript.code2172.ch.njol.skript.sections;

import java.util.Iterator;
import java.util.Map;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.compile.LoopRun;

/** What a loop knows of a run is in one object for each event, the number of rounds as well. */
public class SecLoop extends weft.skript.code.ch.njol.skript.lang.LoopSection {

    private Map<Event, RunState> states;

    /** That of the common one, only named here. */
    public LoopRun weft$run;

    private native long weft$getLoopCounter(Event event);

    /** Before it was the one of the class above. */
    @Replace
    public long getLoopCounter(final Event event) {
        final LoopRun run = LoopRun.of(this.weft$run, event);
        return run == null ? this.weft$getLoopCounter(event) : run.counter;
    }

    /** From here on the loop runs in Skript's own way. */
    @Add
    public void weft$leave(final LoopRun run) {
        this.weft$run = run.outer;
        final RunState state = new RunState();
        state.iterator = run.values;
        state.previous = run.previous;
        state.current = run.current;
        state.next = run.ahead;
        state.counter = run.counter;
        this.states.put(run.event, state);
    }

    private static final class RunState {
        Iterator<?> iterator;
        Object previous;
        Object current;
        Object next;
        long counter;
    }
}
