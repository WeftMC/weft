package weft.net;

import io.netty.channel.SingleThreadEventLoop;
import io.netty.channel.local.LocalChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.EventExecutor;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The looks at real network threads. */
class LoopGroupTest {

    private static LoopLoad.Group group(final NioEventLoopGroup loops) {
        final List<SingleThreadEventLoop> list = new ArrayList<>();
        for (final EventExecutor loop : loops) {
            list.add((SingleThreadEventLoop) loop);
        }
        return new LoopLoad.Group(list.toArray(new SingleThreadEventLoop[0]), false);
    }

    /** One look. */
    private static void look(final LoopLoad.Group group) {
        for (int i = 0; i < 20; ++i) {
            group.tick();
        }
    }

    /** The clock and the processor time of a thread, read shortly before or behind a look. */
    private record Reading(long clock, long cpu) {

        static Reading of(final long thread) {
            return new Reading(System.nanoTime(), ManagementFactory.getThreadMXBean().getThreadCpuTime(thread));
        }
    }

    /**
     * How busy a thread is taken for follows the processor time that it really got. How much that is on a machine with many other programs nobody can say, so it is read here as well, before and behind each look: between
     * two looks its share lies between two numbers, and what the look makes of all the shares lies between what it would make of the lower and of the upper ones.
     */
    @Test
    void aBusyThreadIsSeen() throws Exception {
        assumeTrue(ManagementFactory.getThreadMXBean().isThreadCpuTimeSupported() && ManagementFactory.getThreadMXBean().isThreadCpuTimeEnabled());
        final NioEventLoopGroup loops = new NioEventLoopGroup(2);
        try {
            final LoopLoad.Group group = group(loops);
            final SingleThreadEventLoop busy = group.next();
            busy.register(new NioSocketChannel()).sync();
            final long thread = busy.submit(() -> Thread.currentThread().threadId()).get();
            look(group); // the thread tells its id
            busy.submit(() -> { }).sync();
            Reading before = Reading.of(thread);
            look(group); // the first one that knows its time, from here on it counts
            Reading behind = Reading.of(thread);
            double low = 0.0;
            double high = 0.0;
            double most = 0.0;
            final long end = System.nanoTime() + 20_000_000_000L;
            for (int i = 0; i < 6 || most <= 0.6 && System.nanoTime() < end; ++i) {
                spin(busy, 200L);
                final Reading nextBefore = Reading.of(thread);
                look(group);
                final Reading nextBehind = Reading.of(thread);
                low = follow(low, Math.max(0.0, (double) (nextBefore.cpu - behind.cpu) / (nextBehind.clock - before.clock)));
                high = follow(high, Math.min(1.0, (double) (nextBehind.cpu - before.cpu) / (nextBefore.clock - behind.clock)));
                before = nextBefore;
                behind = nextBehind;
                most = Math.max(most, low);
                final int percent = percent(group);
                assertTrue(percent >= 100.0 * low - 1.0 && percent <= 100.0 * high + 1.0, percent + " % is not between " + 100.0 * low + " and " + 100.0 * high + ", look " + i);
            }
            assertTrue(most > 0.0, "a thread that never waits got nothing in all this time");
            if (low > 0.5) { // more than half of a processor: nobody else comes to it
                for (int i = 0; i < 5; ++i) {
                    assertTrue(group.next() != busy);
                }
            } else {
                System.out.println("LoopGroupTest: the machine is so full that the busy thread got " + Math.round(100.0 * most) + " % at most. Who gets the next connection was not looked at, LoopLoadTest has that rule");
            }
        } finally { // its threads would keep a test run alive for ever
            loops.shutdownGracefully(0L, 1L, TimeUnit.SECONDS).sync();
        }
    }

    /** The rule of {@link LoopLoad}: more is noticed at once and forgotten slowly. If it gets a smaller share, or starts from a smaller number, the result is never a greater one. */
    private static double follow(final double busy, final double share) {
        return busy + (share - busy) * (share > busy ? 0.4 : 0.1);
    }

    private static void spin(final SingleThreadEventLoop loop, final long millis) throws InterruptedException {
        final long until = System.nanoTime() + millis * 1_000_000L;
        loop.execute(() -> {
            while (System.nanoTime() < until) {
                Thread.onSpinWait();
            }
        });
        Thread.sleep(millis + 10L);
    }

    private static int percent(final LoopLoad.Group group) {
        final List<String> lines = group.describe();
        assertEquals(2, lines.size(), lines.toString());
        return Integer.parseInt(lines.get(1).replaceAll(".*?(\\d+) % busy.*", "$1"));
    }

    /** The server thread asks. Whatever has happened to a network thread must not end the server. */
    @Test
    void aThreadThatHasEnded() throws Exception {
        final NioEventLoopGroup loops = new NioEventLoopGroup(2);
        final LoopLoad.Group group = group(loops);
        group.next().register(new NioSocketChannel()).sync();
        look(group);
        loops.shutdownGracefully(0L, 1L, TimeUnit.SECONDS).sync();
        loops.terminationFuture().sync();
        look(group);
        look(group);
        group.describe();
        LoopLoad.cpuSinceLast();
        LoopLoad.cpuSinceLast();
    }

    /** As plugins make them for players that are not there. */
    @Test
    void aChannelWithNothingBehindIt() {
        assertEquals(0L, LoopLoad.waiting(null));
        assertEquals(0L, LoopLoad.waiting(new LocalChannel() {
            @Override
            public Unsafe unsafe() {
                return null;
            }
        }));
    }
}
