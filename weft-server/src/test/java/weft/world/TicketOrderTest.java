package weft.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import ca.spottedleaf.moonrise.patches.chunk_system.ticket.ChunkSystemTicketType;
import ca.spottedleaf.moonrise.patches.chunk_system.util.stream.TicketSet;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.TreeSet;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

/** The tickets of a chunk stay in Paper's order, whatever happens to them. */
class TicketOrderTest {

    static { // the types of tickets are in a registry
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final TicketType<Long> PLAYER = numbers("player");
    private static final TicketType<Long> DELAYED = numbers("delayed");
    private static final TicketType<Long> OTHER_NUMBERS = ChunkSystemTicketType.<Long>create("other", (a, b) -> Long.compare(b, a)); // the other way round, and nobody has said that they are numbers
    private static final TicketType<String> NAMES = ChunkSystemTicketType.create("names", String::compareTo);
    private static final TicketType<Unit> UNIT = ChunkSystemTicketType.create("unit", (a, b) -> 0);
    private static final long[] FAR = {-5L, -1L, 0L, (1L << 26) - 2L, (1L << 26) - 1L, 1L << 26, (1L << 26) + 1L, Long.MAX_VALUE};

    private static TicketType<Long> numbers(final String name) {
        final TicketType<Long> type = ChunkSystemTicketType.create(name, Long::compareTo);
        type.weft$byNumber = true;
        return type;
    }

    private static Ticket any(final SplittableRandom random, final int keys) {
        final int level = 30 + random.nextInt(4);
        final long key = random.nextInt(12) == 0 ? FAR[random.nextInt(FAR.length)] : random.nextInt(keys);
        return switch (random.nextInt(8)) {
            case 0 -> new Ticket<>(UNIT, level, Unit.INSTANCE);
            case 1 -> new Ticket<>(NAMES, level, "n" + key);
            case 2 -> new Ticket<>(OTHER_NUMBERS, level, (Object) key);
            case 3, 4 -> new Ticket<>(DELAYED, level, (Object) key);
            default -> new Ticket<>(PLAYER, level, (Object) key);
        };
    }

    @Test
    void sameOrderAsPaper() {
        for (long seed = 0; seed < 60; ++seed) {
            final SplittableRandom random = new SplittableRandom(seed);
            final int keys = 1 << random.nextInt(1, 10);
            TicketSet tickets = new TicketSet(4);
            final TreeSet<Ticket> expected = new TreeSet<>();
            for (int i = 0; i < 4000; ++i) {
                final Ticket ticket = any(random, keys);
                switch (random.nextInt(10)) {
                    case 0, 1, 2 -> {
                        final Ticket before = expected.floor(ticket);
                        final boolean known = expected.contains(ticket);
                        assertSame(known ? before : ticket, tickets.replace(ticket));
                        expected.remove(ticket);
                        expected.add(ticket);
                    }
                    case 3 -> assertEquals(expected.add(ticket), tickets.add(ticket));
                    case 4 -> {
                        final Ticket known = expected.contains(ticket) ? expected.floor(ticket) : null;
                        assertSame(known, tickets.removeAndGet(ticket));
                        expected.remove(ticket);
                    }
                    case 5 -> assertEquals(expected.remove(ticket), tickets.remove(ticket));
                    case 6 -> assertEquals(expected.contains(ticket), tickets.weft$has(ticket));
                    case 7 -> {
                        if (random.nextInt(20) == 0) {
                            final int level = 30 + random.nextInt(4);
                            assertEquals(expected.removeIf(one -> one.getTicketLevel() == level && one.hashCode() % 2 == 0), tickets.removeIf(one -> one.getTicketLevel() == level && one.hashCode() % 2 == 0));
                        } else if (random.nextInt(200) == 0) {
                            tickets.clear();
                            expected.clear();
                        } else if (!expected.isEmpty()) {
                            final var iterator = tickets.iterator();
                            expected.remove(iterator.next());
                            iterator.remove();
                        }
                    }
                    case 8 -> { // the set removes what has run out by itself
                        if (random.nextInt(20) == 0) {
                            final List<Ticket> due = new ArrayList<>();
                            for (final Ticket one : expected) {
                                final boolean out = random.nextInt(4) == 0;
                                one.moonrise$setRemoveDelay(out ? 1L : random.nextBoolean() ? 2L : Long.MIN_VALUE);
                                if (out) {
                                    due.add(one);
                                }
                            }
                            final Ticket[] gone = new Ticket[expected.size()];
                            assertEquals(due.size(), tickets.expireAndRemoveInto(gone));
                            for (int j = 0; j < due.size(); ++j) {
                                assertSame(due.get(j), gone[j]);
                            }
                            expected.removeAll(due);
                        }
                    }
                    default -> tickets = random.nextInt(10) == 0 ? tickets.copy() : tickets;
                }
                if (i % 16 == 0) {
                    assertArrayEquals(expected.toArray(), tickets.toArray());
                }
            }
        }
    }
}
