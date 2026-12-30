package weft.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import org.junit.jupiter.api.Test;

/** Several areas may send the first moves of a server at the same moment: whoever knows the numbers of these packets writes them, whatever the others are still doing. */
class TapeFormatTest {

    private static final int THREADS = 6;
    private static final int ROUNDS = 300;

    @Test
    void theNumbersOfThePacketsDoNotGoAwayOnceMore() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Field server = MinecraftServer.class.getDeclaredField("SERVER"), known = Tape.class.getDeclaredField("known"), ids = Tape.class.getDeclaredField("IDS");
        final Method find = Tape.class.getDeclaredMethod("findFormat");
        for (final java.lang.reflect.AccessibleObject each : new java.lang.reflect.AccessibleObject[] {server, known, ids, find}) {
            each.setAccessible(true);
        }
        final Object before = server.get(null);
        final DedicatedServer mocked = mock(DedicatedServer.class);
        when(mocked.getCompressionThreshold()).thenReturn(256);
        final AtomicInteger looked = new AtomicInteger(), missing = new AtomicInteger(), failed = new AtomicInteger();
        try {
            server.set(null, mocked);
            final CyclicBarrier start = new CyclicBarrier(THREADS, () -> {
                try {
                    known.set(null, false);
                } catch (final IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            });
            final Thread[] threads = new Thread[THREADS];
            for (int i = 0; i < THREADS; ++i) {
                threads[i] = new Thread(() -> {
                    try {
                        for (int round = 0; round < ROUNDS; ++round) {
                            start.await();
                            if (!(boolean) known.get(null)) { // as whoever writes a move
                                find.invoke(null);
                            }
                            for (int again = 0; again < 200; ++again) {
                                for (final int id : (int[]) ids.get(null)) {
                                    looked.incrementAndGet();
                                    if (id < 0) {
                                        missing.incrementAndGet();
                                    }
                                }
                            }
                        }
                    } catch (final Exception e) {
                        failed.incrementAndGet();
                        start.reset();
                    }
                });
                threads[i].start();
            }
            for (final Thread thread : threads) {
                thread.join(60_000L);
            }
        } finally {
            known.set(null, false);
            server.set(null, before);
        }
        assertEquals(0, failed.get());
        assertTrue(looked.get() == THREADS * ROUNDS * 200 * 6, () -> looked + " numbers looked at");
        assertEquals(0, missing.get(), () -> missing + " of " + looked + " times a packet had no number");
    }
}
