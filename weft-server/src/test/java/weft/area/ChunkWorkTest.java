package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.task.ChunkFullTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;
import weft.lane.Lane;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ChunkWorkTest {

    private static final int CHUNKS = 200;

    /** The server thread waits for one chunk, and meanwhile the chunk system gives it another one that has been loaded. What comes with that one comes into the land of an area, which must not be in a turn. */
    @Test
    void whoeverWaitsForAChunkAsksTheAreasAroundTheOthersThatComeMeanwhile() throws InterruptedException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread main = new TickThread(() -> {
            try {
                chunks();
            } catch (final Throwable thrown) {
                failure.set(thrown);
            }
        }, "test main");
        main.setDaemon(true);
        main.start();
        main.join(60_000L);
        assertFalse(main.isAlive(), "it hangs");
        assertNull(failure.get(), () -> failure.get().toString());
    }

    private static void chunks() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Area area = new Area(null, 0, false);
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        final AreaMap map = Mockito.mock(AreaMap.class);
        Mockito.when(map.isDivided()).thenReturn(true);
        Mockito.when(map.at(Mockito.anyInt(), Mockito.anyInt())).thenReturn(area);
        Unsafely.set(ServerLevel.class, "weft$areas", level, map);
        final AtomicBoolean inTurn = new AtomicBoolean();
        final AtomicBoolean over = new AtomicBoolean();
        final AtomicInteger turns = new AtomicInteger();
        final AtomicInteger left = new AtomicInteger(1);
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        Crew.start(1);
        Areas.begin(true);
        Crew.publish(new Work() {
            @Override
            protected void work() {
                if (Crew.slot() != 1) {
                    return; // a spare thread
                }
                final Here here = Here.now();
                here.enter(area);
                try {
                    while (!over.get()) {
                        Lane.between(here);
                        inTurn.set(true);
                        spin(20_000L);
                        inTurn.set(false);
                        turns.incrementAndGet();
                    }
                } catch (final Throwable failure) {
                    thrown.compareAndSet(null, failure);
                } finally {
                    here.leave();
                    left.decrementAndGet();
                }
            }
        }, 1);
        while (turns.get() == 0 && thrown.get() == null) {
            Lane.serve();
        }
        final int[] came = new int[1];
        final int[] inTheMiddle = new int[1];
        final ChunkFullTask loaded = Mockito.mock(ChunkFullTask.class);
        Mockito.doAnswer(call -> {
            ++came[0];
            for (int i = 0; i < 10; ++i) {
                if (inTurn.get()) {
                    ++inTheMiddle[0];
                    break;
                }
                spin(5_000L);
            }
            return null;
        }).when(loaded).run();
        for (int i = 0; i < CHUNKS; ++i) {
            ChunkWork.task(level, 3, 3, loaded).run(); // as ServerChunkCache.MainThreadExecutor does it for whoever waits
            Lane.over();
            Lane.serve();
            spin(30_000L);
        }
        over.set(true);
        while (left.get() != 0) {
            Lane.serve();
        }
        Crew.withdraw();
        Areas.end();
        Crew.stop();
        assertNull(thrown.get(), () -> thrown.get().toString());
        assertEquals(CHUNKS, came[0]);
        assertTrue(turns.get() > 1);
        assertEquals(0, inTheMiddle[0], "chunks came into land that was in the middle of a turn");
    }

    private static void spin(final long nanos) {
        for (final long start = System.nanoTime(); System.nanoTime() - start < nanos; ) {
            Thread.onSpinWait();
        }
    }
}
