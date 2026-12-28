package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.RegisteredListener;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;
import weft.lane.Lane;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What a player does with his hands is done by the server thread as a whole as soon as somebody listens to a part of it: no listener for somebody else may come between the event and what is written after it. */
class HandsTest {

    private static final RegisteredListener LISTENER = new RegisteredListener(new Listener() { }, (listener, event) -> { }, EventPriority.NORMAL, null, false);

    @Test
    void theServerThreadDoesItIfSomebodyListens() throws Exception {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final ServerGamePacketListenerImpl listener = Mockito.mock(ServerGamePacketListenerImpl.class);
        Unsafely.set(ServerGamePacketListenerImpl.class, "weft$packets", listener, new ConcurrentLinkedQueue<>());
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            assertEquals(List.of("hands area", "move area"), run(listener, null));
            assertEquals(List.of("hands area", "move area"), run(listener, PlayerMoveEvent.getHandlerList()), "that has nothing to do with the hands");
            assertEquals(List.of("hands server", "move area"), run(listener, PlayerSwapHandItemsEvent.getHandlerList()));
            assertEquals(List.of("hands area", "hands server"), called(listener), "an event that is not in the list is in it from the first time on");
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        main.start();
        main.join(60_000L);
        assertTrue(!main.isAlive(), "it hangs");
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    /** Called in the middle of a packet for the hands, and in no list. */
    private static final class Unknown extends Event {

        private static final HandlerList HANDLERS = new HandlerList();

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }
    }

    private static List<String> called(final ServerGamePacketListenerImpl listener) {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>();
        final Runnable packet = () -> {
            ran.add("hands " + (Thread.currentThread() == server ? "server" : "area"));
            try {
                Lane.call(Here.now(), new Unknown());
            } catch (final NullPointerException none) {
                assertNull(Bukkit.getServer(), "only because there is no server here that could call it");
            }
        };
        run(listener, Unknown.HANDLERS, List.of(new PacketRound.Queued(listener, true, true, packet), new PacketRound.Queued(listener, true, true, packet)));
        return ran;
    }

    private static List<String> run(final ServerGamePacketListenerImpl listener, final HandlerList heard) {
        final Thread server = Thread.currentThread();
        final List<String> ran = new ArrayList<>(); // one after the other: the area waits meanwhile
        final List<PacketRound.Queued> packets = new ArrayList<>();
        for (final boolean hands : new boolean[] {true, false}) {
            packets.add(new PacketRound.Queued(listener, true, hands, () -> ran.add((hands ? "hands " : "move ") + (Thread.currentThread() == server ? "server" : "area"))));
        }
        run(listener, heard, packets);
        return ran;
    }

    private static void run(final ServerGamePacketListenerImpl listener, final HandlerList heard, final List<PacketRound.Queued> packets) {
        final Area area = new Area(null, 0, false);
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final AtomicBoolean done = new AtomicBoolean();
        if (heard != null) {
            heard.register(LISTENER);
        }
        Crew.start(1);
        Areas.begin(true);
        try {
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    if (Crew.slot() != 1) {
                        return; // a spare thread
                    }
                    final Here here = Here.now();
                    here.enter(area);
                    try {
                        for (final PacketRound.Queued packet : packets) {
                            packet.run();
                            assertTrue(!here.hands);
                        }
                    } catch (final Throwable failure) {
                        thrown.set(failure);
                    } finally {
                        here.leave();
                        done.set(true);
                        Lane.wakeMain();
                    }
                }
            }, 1);
            Lane.serveUntil(done::get);
        } finally {
            Crew.withdraw();
            Areas.end();
            Crew.stop();
            if (heard != null) {
                heard.unregister(LISTENER);
            }
        }
        assertNull(thrown.get(), () -> thrown.get().toString());
    }
}
