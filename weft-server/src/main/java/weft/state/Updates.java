package weft.state;

import alternate.current.wire.WireHandler;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.jspecify.annotations.Nullable;
import weft.lane.Lane;

/**
 * The work that a changed block makes for its neighbours: a stack that is worked off before the change returns, and what Alternate Current remembers of a net of wires.
 * In Paper each level has one of them. Two turns at the same time would put their neighbours on the same stack, so each has its own while the tables are {@link Shared}. The
 * server thread uses that of the turn whose listeners it calls: what a listener changes comes after what the turn has begun, as in Paper. But not what it changes in the land of another area: the turn
 * would do that later, when the other area does not rest any more. That has a stack of its own, and is done at once.
 */
public final class Updates {

    public final CollectingNeighborUpdater neighbors;
    public final WireHandler wires;
    /** What the server thread does elsewhere while {@link #neighbors} is in the middle of something. */
    private final CollectingNeighborUpdater elsewhere;

    private Updates(final ServerLevel level, final int maxChained) {
        this.neighbors = new CollectingNeighborUpdater(level, maxChained);
        this.elsewhere = new CollectingNeighborUpdater(level, maxChained);
        this.wires = new WireHandler(level);
    }

    /** Those of a level. As many as there are threads. */
    public static final class All {

        private final ServerLevel level;
        private final int maxChained;
        private final ConcurrentHashMap<TurnState, Updates> byTurn = new ConcurrentHashMap<>();
        private volatile @Nullable Consumer<BlockPos> listener;

        public All(final ServerLevel level, final int maxChained) {
            this.level = level;
            this.maxChained = maxChained;
        }

        /** The stack for a change at this place. */
        public CollectingNeighborUpdater at(final BlockPos pos) {
            final Updates now = this.now();
            return now.neighbors.weft$isBusy() && Lane.isElsewhere(this.level, pos) ? now.elsewhere : now.neighbors;
        }

        public Updates now() {
            final TurnState turn = TurnState.now();
            final Updates known = this.byTurn.get(turn);
            return known != null ? known : this.byTurn.computeIfAbsent(turn, key -> {
                final Updates made = new Updates(this.level, this.maxChained);
                made.neighbors.setDebugListener(this.listener);
                made.elsewhere.setDebugListener(this.listener);
                return made;
            });
        }

        /** Where the level gives it to its own updater, while nothing else runs: that of a player who watches neighbour updates, else null. */
        public void setDebugListener(final @Nullable Consumer<BlockPos> listener) {
            if (listener == null && this.listener == null) {
                return;
            }
            this.listener = listener;
            for (final Updates updates : this.byTurn.values()) {
                updates.neighbors.setDebugListener(listener);
                updates.elsewhere.setDebugListener(listener);
            }
        }
    }
}
