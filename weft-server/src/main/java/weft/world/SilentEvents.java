package weft.world;

import org.bukkit.event.block.BlockPhysicsEvent;
import weft.Switch;

/**
 * Events that Paper builds and calls thousands of times per tick, also when nobody listens. Without listeners they change
 * nothing. The list of listeners is read at every call: a listener that is registered in the middle of a tick gets the
 * next event. The search of the hoppers was here too, until Paper did it itself.
 */
public final class SilentEvents {

    private static final Switch PHYSICS = Switch.of("physicsEvent", true);

    private SilentEvents() {
    }

    public static boolean skipPhysics() {
        return PHYSICS.on() && BlockPhysicsEvent.getHandlerList().getRegisteredListeners().length == 0;
    }
}
