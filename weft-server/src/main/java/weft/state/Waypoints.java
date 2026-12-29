package weft.state;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.waypoints.ServerWaypointManager;
import net.minecraft.world.waypoints.WaypointTransmitter;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * What the tick threads want from the locator bar ({@link ServerWaypointManager}) while several of them tick. New in 1.21.11.
 *
 * <p>One list for all levels, because who goes from one level to another leaves the first and enters the second, and his client has to be told in that order.
 * Who only moved is remembered once: the last position is what counts, and it is the one he has when all are at rest.</p>
 *
 * <p>Changes of a level's tables come first, then the moves. As in Paper the state afterwards is that of the last move; what is missing are the steps in between, if somebody
 * moves several times in one tick.</p>
 *
 * <p>The server thread leaves notes too while it handles all the packets that have come since the last tick ({@link #beginPackets}): one packet of a player who moves asks up to five times, and each time
 * all others are looked at twice. With 160 players on a field that took longer than the next packets needed to come, the loop did not end, and the watchdog ended the server (Paper as well).</p>
 */
public final class Waypoints {

    public static final Waypoints OF_ALL_LEVELS = new Waypoints();

    private record Move(ServerWaypointManager manager, WaypointTransmitter who, boolean receives) {
    }

    private static final Switch ONCE = Switch.of("waypoints.once", true);

    /** Of the server thread: it handles packets, and nobody else ticks. */
    private boolean packets;

    // guarded by this
    private List<Runnable> changes = new ArrayList<>();
    private Set<Move> moves = new LinkedHashSet<>();

    Waypoints() {
    }

    /** Any tick thread: somebody comes, goes, or shows himself differently. */
    public synchronized void change(final Runnable change) {
        this.changes.add(change);
    }

    /** Any tick thread: one who is shown has moved. */
    public void moved(final ServerWaypointManager manager, final WaypointTransmitter shown) {
        this.add(new Move(manager, shown, false));
    }

    /** Any tick thread: one who has the bar has moved. */
    public void moved(final ServerWaypointManager manager, final ServerPlayer receiver) {
        this.add(new Move(manager, receiver, true));
    }

    private synchronized void add(final Move move) {
        this.moves.add(move);
    }

    /** Server thread, for those who have moved: whether it is only noted now. */
    public boolean areNoted() {
        return Shared.isShared() || this.packets;
    }

    /**
     * Server thread, before it handles many packets. Who comes and goes meanwhile is written at once, as always.
     *
     * @return for {@link #endPackets}
     */
    public boolean beginPackets() {
        if (this.packets || !ONCE.on()) {
            return false;
        }
        this.packets = true;
        return true;
    }

    public void endPackets(final boolean begun) {
        if (!begun) {
            return;
        }
        this.packets = false;
        final List<Move> moves;
        synchronized (this) {
            moves = Weft.VERIFY ? List.copyOf(this.moves) : List.of();
        }
        this.catchUp();
        for (final Move move : moves) {
            final String stale = move.manager.weft$stale(move.who, move.receives);
            Verify.check("waypoints.once", stale == null, () -> stale);
        }
    }

    /** Server thread, when nobody else ticks any more and {@link Shared#isShared} is false again. */
    void catchUp() {
        final List<Runnable> changes;
        final Set<Move> moves;
        synchronized (this) {
            if (this.changes.isEmpty() && this.moves.isEmpty()) {
                return;
            }
            changes = this.changes;
            moves = this.moves;
            this.changes = new ArrayList<>();
            this.moves = new LinkedHashSet<>();
        }
        for (final Runnable change : changes) {
            change.run();
        }
        for (final Move move : moves) {
            if (!move.receives) {
                move.manager.updateWaypoint(move.who); // asks itself whether he is still shown
            } else if (move.manager.weft$receives((ServerPlayer)move.who)) {
                move.manager.updatePlayer((ServerPlayer)move.who);
            }
        }
    }
}
