package weft.skript.code213.ch.njol.skript.variables;

import java.util.Map;
import org.bukkit.event.Event;
import weft.compat.ClassTemplate.Add;
import weft.skript.Changes;
import weft.skript.Name;

/** What {@link weft.skript.LoopValues} asks. */
public class Variables {

    static VariablesMap variables;
    private static Map<Event, VariablesMap> localVariables;

    public static native Object getVariable(String name, Event event, boolean local);

    public static native Object weft$get(Name name, Event event, boolean local);

    public static native Changes weft$changes(Name name);

    /** What {@link #weft$writes} counts for the local variables of this event, null if it has none. */
    @Add
    public static Object weft$localsOf(final Event event) {
        return localVariables.get(event);
    }

    /** Whether the tree has the same values as the map, see {@link VariablesMap#weft$apart}. Skript looks into the map for each name of a loop. */
    @Add
    public static boolean weft$treeSaysAll(final boolean local, final Object of) {
        return !(local ? (VariablesMap) of : variables).weft$apart;
    }

    /** Another number after each change, of the local variables of an event or of the {@link Changes} of a global list. */
    @Add
    public static int weft$writes(final Object of, final int stripe) {
        return of instanceof final Changes changes ? stripe < 0 ? changes.writes() : changes.writes(stripe) : ((VariablesMap) of).weft$writes;
    }
}
