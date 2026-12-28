package weft.skript.code2161.ch.njol.skript.sections;

import java.util.Iterator;
import java.util.Map;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.compat.ClassTemplate.Replace;
import weft.skript.compile.LoopRun;

public class SecLoop extends weft.skript.code.ch.njol.skript.lang.LoopSection {

    private transient Map<Event, Object> current;
    private transient Map<Event, Iterator<?>> iteratorMap;
    private transient Map<Event, Object> previous;
    /** For each event since 2.16.1, before it was one for all. */
    private transient Map<Event, Object> next;

    private boolean loopPeeking;

    /** That of the common one, only named here. */
    public LoopRun weft$run;

    private native Object weft$getNext(Event event);

    /** Since 2.16.1 whoever asks twice gets the same value, before it was the one after it. */
    @Replace
    public Object getNext(final Event event) {
        final LoopRun run = LoopRun.of(this.weft$run, event);
        if (run == null) {
            return this.weft$getNext(event);
        }
        return !this.loopPeeking ? null : run.ahead != null ? run.ahead : run.peek();
    }

    /** From here on the loop runs in Skript's own way. */
    @Add
    public void weft$leave(final LoopRun run) {
        this.weft$run = run.outer;
        this.iteratorMap.put(run.event, run.values);
        this.current.put(run.event, run.current);
        this.previous.put(run.event, run.previous);
        if (run.ahead != null) {
            this.next.put(run.event, run.ahead);
        }
        this.weft$count(run);
    }
}
