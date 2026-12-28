package weft.state;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A border of a plugin that players in several areas have: each of their turns ticks it, and it moves by one step in a tick. New in 1.21.11, before it moved by the clock. */
class BorderTest {

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void itMovesOnceInATick() throws Exception {
        final int ticks = 100_000;
        final int threads = 3;
        final int before = MinecraftServer.currentTick;
        final WorldBorder shared = new WorldBorder();
        final WorldBorder alone = new WorldBorder();
        final AtomicReference<Throwable> wrong = new AtomicReference<>();
        try {
            shared.lerpSizeBetween(100_000.0, 10.0, 2L * ticks, 0L);
            alone.lerpSizeBetween(100_000.0, 10.0, 2L * ticks, 0L);
            final AtomicInteger go = new AtomicInteger();
            final AtomicInteger done = new AtomicInteger();
            final Thread[] all = new Thread[threads];
            for (int i = 0; i < threads; ++i) {
                all[i] = new Thread(() -> {
                    for (int tick = 1; tick <= ticks; ++tick) {
                        while (go.get() < tick) { // spins: whoever is woken comes too late to meet the others
                            Thread.onSpinWait();
                        }
                        shared.tick();
                        done.incrementAndGet();
                    }
                });
                all[i].setDaemon(true);
                all[i].start();
            }
            for (int tick = 1; tick <= ticks; ++tick) {
                ++MinecraftServer.currentTick;
                alone.tick();
                go.set(tick);
                while (done.get() < tick * threads) {
                    Thread.onSpinWait();
                }
                if (shared.getSize() != alone.getSize()) {
                    wrong.compareAndSet(null, new AssertionError(shared.getSize() + " instead of " + alone.getSize() + " in tick " + tick));
                }
            }
            for (final Thread thread : all) {
                thread.join();
            }
        } finally {
            MinecraftServer.currentTick = before;
        }
        assertNull(wrong.get(), () -> String.valueOf(wrong.get()));
        assertEquals(alone.getSize(), shared.getSize());
    }
}
