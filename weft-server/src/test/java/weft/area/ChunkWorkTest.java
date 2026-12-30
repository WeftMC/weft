package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.task.ChunkFullTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;
import weft.lane.Lane;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The tasks of the chunk system while areas run. */
class ChunkWorkTest {

    /** The server thread runs the queue also while it waits for some other chunk. A chunk that has been loaded brings entities and blocks: nobody may be in the middle of a turn where it comes. */
    @Test
    void aLoadedChunkAsksItsAreaAlsoWhileTheServerThreadWaits() throws InterruptedException, ReflectiveOperationException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final int chunks = 200;
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final int[] came = new int[1];
        final int[] inTurn = new int[1];
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        final AreaMap map = Mockito.mock(AreaMap.class);
        final Area area = new Area(null, 0, false);
        Mockito.when(map.at(Mockito.anyInt(), Mockito.anyInt())).thenReturn(area);
        Unsafely.set(ServerLevel.class, "weft$areas", level, map);
        final Thread main = new TickThread(() -> {
            final AtomicBoolean turn = new AtomicBoolean();
            final AtomicBoolean over = new AtomicBoolean();
            final AtomicBoolean left = new AtomicBoolean();
            final ChunkFullTask full = Mockito.mock(ChunkFullTask.class);
            Mockito.doAnswer(call -> {
                ++came[0];
                if (turn.get()) {
                    ++inTurn[0];
                }
                return null;
            }).when(full).run();
            Crew.start(1);
            Areas.begin(true);
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    if (Crew.slot() != 1) {
                        return; // a spare thread
                    }
                    final Here here = Here.now();
                    try {
                        here.enter(area);
                        while (!over.get()) {
                            Lane.between(here);
                            turn.set(true);
                            LockSupport.parkNanos(50_000L);
                            turn.set(false);
                        }
                    } catch (final Throwable thrown) {
                        failure.compareAndSet(null, thrown);
                    } finally {
                        if (here.area != null) {
                            here.leave();
                        }
                        left.set(true);
                    }
                }
            }, 1);
            try {
                for (int i = 0; i < chunks; ++i) {
                    while (!turn.get() && !left.get()) {
                        Thread.onSpinWait();
                    }
                    ChunkWork.task(level, 3, -2, full).run(); // as ServerChunkCache.MainThreadExecutor does it for whoever waits for a chunk
                    Lane.over();
                }
            } finally {
                over.set(true);
                while (!left.get()) {
                    Lane.serve();
                }
                Crew.withdraw();
                Areas.end();
                Crew.stop();
            }
        }, "test main");
        main.setUncaughtExceptionHandler((thread, thrown) -> failure.compareAndSet(null, thrown));
        main.start();
        main.join(60_000L);
        assertTrue(!main.isAlive(), "it hangs");
        assertNull(failure.get(), () -> String.valueOf(failure.get()));
        assertEquals(chunks, came[0]);
        assertEquals(0, inTurn[0], "chunks that came in the middle of a turn, of " + chunks);
    }
}
