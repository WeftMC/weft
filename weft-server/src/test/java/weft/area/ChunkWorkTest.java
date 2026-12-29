package weft.area;

import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.task.ChunkFullTask;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import weft.entity.Unsafely;
import weft.lane.Lane;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A chunk that has been loaded comes into a level whose areas run. */
class ChunkWorkTest {

    private static final int CHUNKS = 2_000;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** What the area and a chunk that comes both write. Plain memory: only the lane brings it from one thread to the other. */
    private static final class Land {
        long value;
        boolean inTurn;
    }

    /** The server thread waits for some other chunk and takes what the chunk system has for it meanwhile: such a task is not one that {@link ChunkWork#run} has begun. */
    @Test
    void itsAreaRestsAlsoWhileTheServerThreadWaitsForAnotherChunk() throws InterruptedException, ReflectiveOperationException {
        assumeTrue(Areas.ENABLED, "needs -Dweft.areas=true");
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        final AreaMap areas = new AreaMap(level);
        final Area area = new Area(null, 0, false); // without the tables of a level: there is none
        Unsafely.set(AreaMap.class, "whole", areas, area);
        Unsafely.set(AreaMap.class, "all", areas, List.of(area));
        Unsafely.set(ServerLevel.class, "weft$areas", level, areas);
        final Land land = new Land();
        final AtomicInteger turns = new AtomicInteger();
        final AtomicInteger came = new AtomicInteger();
        final AtomicInteger inTurn = new AtomicInteger();
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final ChunkFullTask chunk = Mockito.mock(ChunkFullTask.class, Mockito.withSettings().stubOnly());
        Mockito.doAnswer(call -> {
            if (land.inTurn) {
                inTurn.getAndIncrement();
            }
            ++land.value;
            came.getAndIncrement();
            return null;
        }).when(chunk).run();
        final Thread main = new TickThread(() -> {
            Crew.start(1);
            Areas.begin(true);
            Crew.publish(new Work() {
                @Override
                protected void work() {
                    final Here here = Here.now();
                    here.enter(area);
                    try {
                        while (came.get() < CHUNKS && thrown.get() == null) {
                            Lane.between(here);
                            land.inTurn = true;
                            for (int i = 0; i < 200; ++i) {
                                ++land.value;
                                Thread.onSpinWait();
                            }
                            land.inTurn = false;
                            turns.getAndIncrement();
                        }
                    } catch (final Throwable failure) {
                        thrown.compareAndSet(null, failure);
                    } finally {
                        here.leave();
                    }
                }
            }, 1);
            for (int i = 0; i < CHUNKS; ++i) {
                for (final int before = turns.get(); turns.get() == before && thrown.get() == null; ) { // it runs again
                    Lane.serve();
                    Thread.onSpinWait();
                }
                ChunkWork.task(level, i % 40, 3, chunk).run();
                Lane.over();
            }
            Crew.withdraw();
            Areas.end();
            Crew.stop();
        }, "test main");
        main.setUncaughtExceptionHandler((thread, failure) -> thrown.compareAndSet(null, failure));
        main.setDaemon(true);
        main.start();
        main.join(60_000L);
        assertFalse(main.isAlive(), "it hangs");
        assertNull(thrown.get(), () -> thrown.get().toString());
        assertEquals(CHUNKS, came.get());
        assertEquals(0, inTurn.get(), "chunks came in the middle of a turn of their area");
        assertTrue(turns.get() >= CHUNKS);
        assertEquals(turns.get() * 200L + CHUNKS, land.value);
    }
}
