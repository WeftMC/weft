package weft.net;

import io.netty.channel.SingleThreadEventLoop;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.EventExecutor;
import io.papermc.paper.configuration.GlobalConfigTestingBase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.Switch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Who is in the air while his network thread is full. */
class LateFlyingTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        GlobalConfigTestingBase.setupGlobalConfigForTest(net.minecraft.core.RegistryAccess.EMPTY); // Connection asks for it
    }

    /** One look at the threads. */
    private static void look(final LoopLoad.Group group) {
        for (int i = 0; i < 20; ++i) {
            group.tick();
        }
    }

    private static int skipped(final LateFlying flying, final Connection connection, final int ticks) {
        int skipped = 0;
        for (int i = 0; i < ticks; ++i) {
            if (flying.skips(connection, false)) {
                ++skipped;
            }
        }
        return skipped;
    }

    @Test
    void ticksAreLeftOutOnlyWhileHisThreadIsLateAndNotForEver() throws Exception {
        assumeTrue(Switch.of("net.lateflying", true).enabled());
        final NioEventLoopGroup loops = new NioEventLoopGroup(2);
        final CountDownLatch goOn = new CountDownLatch(1);
        try {
            final List<SingleThreadEventLoop> list = new ArrayList<>();
            for (final EventExecutor loop : loops) {
                list.add((SingleThreadEventLoop) loop);
            }
            final LoopLoad.Group group = new LoopLoad.Group(list.toArray(new SingleThreadEventLoop[0]), false);
            final Connection late = connection(list.get(0));
            final Connection other = connection(list.get(1));
            final LateFlying flying = new LateFlying();

            look(group);
            list.get(0).submit(() -> { }).sync(); // the first question is answered
            assertEquals(0, skipped(flying, late, 1_000), "his thread has time, so every tick counts as in Paper");
            assertFalse(flying.lands());

            list.get(0).execute(() -> {
                try {
                    goOn.await(60L, TimeUnit.SECONDS);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            look(group);
            Thread.sleep(1_200L);
            list.get(1).submit(() -> { }).sync();
            assertEquals(0, skipped(new LateFlying(), other, 1_000), "the thread of another player is late, not his");
            for (int i = 0; i < 1_000; ++i) {
                assertFalse(flying.skips(late, true), "something has come from him, and he is in the air");
            }
            assertTrue(flying.skips(late, false), "his landing may still be on its way");
            assertEquals(LateFlying.MOST - 1, skipped(flying, late, 10_000), "it has an end");
            assertTrue(flying.lands());
            assertFalse(flying.lands());
            assertEquals(LateFlying.MOST, skipped(flying, late, 10_000), "after a landing it begins anew");

            goOn.countDown();
            list.get(0).submit(() -> { }).sync();
            look(group);
            list.get(0).submit(() -> { }).sync();
            flying.lands();
            assertEquals(0, skipped(flying, late, 1_000), "his thread has time again");
            assertFalse(flying.skips(new Connection(PacketFlow.SERVERBOUND), false), "somebody whom a plugin has made up has no channel");
            final Connection unregistered = new Connection(PacketFlow.SERVERBOUND);
            unregistered.channel = new NioSocketChannel();
            assertFalse(flying.skips(unregistered, false));
        } finally { // its threads would keep a test run alive for ever
            goOn.countDown();
            loops.shutdownGracefully(0L, 1L, TimeUnit.SECONDS).sync();
        }
    }

    private static Connection connection(final SingleThreadEventLoop loop) throws InterruptedException {
        final Connection connection = new Connection(PacketFlow.SERVERBOUND);
        final NioSocketChannel channel = new NioSocketChannel();
        loop.register(channel).sync();
        connection.channel = channel;
        return connection;
    }
}
