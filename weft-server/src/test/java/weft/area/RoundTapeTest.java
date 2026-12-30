package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import weft.net.Tape;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The server thread notes the tape of an area that it reaches before it sends anything to somebody there. So an area has to know where the thread writes that handles its packets between two ticks, else a player
 * who is taken away in that moment gets two packets in the wrong order.
 */
class RoundTapeTest {

    @Test
    void anAreaKnowsTheTapeOfWhoeverHandlesItsPackets() throws InterruptedException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            Areas.begin(true);
            final Here here = Here.now();
            final Area area = new Area(null, 0, false);
            try {
                final Method handle = PacketRound.class.getDeclaredMethod("handle", Here.class, Area.class);
                handle.setAccessible(true);
                assertNull(area.tape());
                assertThrows(InvocationTargetException.class, () -> handle.invoke(null, here, area)); // it has no level, so it ends there
                assertSame(Tape.MAIN, area.tape());
            } catch (final Throwable thrown) {
                failure.set(thrown);
            } finally {
                here.leave();
                Areas.end();
            }
        }, "test main");
        main.start();
        main.join(60_000L);
        assertNull(failure.get(), () -> failure.get().toString());
    }
}
