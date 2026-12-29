package weft.world;

import ca.spottedleaf.moonrise.patches.chunk_system.util.stream.TicketSet;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import org.jspecify.annotations.Nullable;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * Finds a ticket among those of its chunk. In a crowd each chunk has some for every player, and Paper's search goes from ticket to ticket, each somewhere else in memory. Here the set has a number for
 * each beside it: a smaller number means that the ticket comes before, by level, number of the type and key as in {@link Ticket#compareTo}. Only tickets with the same number are compared as in Paper, and
 * those of players have different ones.
 */
public final class TicketOrder {

    private static final Switch SWITCH = Switch.of("tickets.order", true);
    private static final int KEY_BITS = 26;
    private static final long MOST_KEYS = (1L << KEY_BITS) - 1L;
    private static final int HIGHEST_LEVEL = 63;
    /** The types are counted from 0 on; a chunk system has some twenty. */
    private static final long MOST_TYPES = (1L << 57 - KEY_BITS) - 1L;

    private TicketOrder() {
    }

    /** @param type its keys are compared as numbers if {@link TicketType#weft$byNumber} is set. Of all others only the level and the type are known here */
    public static long of(final TicketType<?> type, final int level, @Nullable final Object key) {
        final long number = type.weft$byNumber && key instanceof final Long id ? Math.clamp(id, 0L, MOST_KEYS) : 0L;
        return (long)Math.clamp(level, 0, HIGHEST_LEVEL) << 57 | Math.min(type.moonrise$getId(), MOST_TYPES) << KEY_BITS | number;
    }

    /** Whether level, type and key are all in the number, none of them at the limit. Then a ticket with the same one is equal, and nobody has to look at it. */
    private static boolean isWhole(final long order) {
        final long number = order & MOST_KEYS;
        final long level = order >>> 57;
        return number != 0L && number != MOST_KEYS && level != 0L && level != HIGHEST_LEVEL && (order >>> KEY_BITS & MOST_TYPES) != MOST_TYPES;
    }

    /** As {@link TicketSet#binarySearch}. */
    public static int find(final Ticket[] tickets, final long[] orders, final int size, final Ticket ticket) {
        if (!SWITCH.on()) {
            return TicketSet.binarySearch(tickets, 0, size, ticket);
        }
        final int index = search(tickets, orders, size, ticket, ticket.weft$order);
        if (Weft.VERIFY) {
            Verify.check("tickets.order", index == TicketSet.binarySearch(tickets, 0, size, ticket), () -> "another place for " + ticket);
        }
        return index;
    }

    private static int search(final Ticket[] tickets, final long[] orders, final int size, final Ticket ticket, final long order) {
        int from = 0;
        for (int to = size; from < to; ) { // the first that is not before it
            final int middle = from + to >>> 1;
            if (orders[middle] < order) {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        if (from < size && orders[from] == order && isWhole(order)) {
            return from;
        }
        int end = from;
        while (end < size && orders[end] == order) {
            ++end;
        }
        return end == from ? ~from : TicketSet.binarySearch(tickets, from, end, ticket);
    }
}
