package weft.turn;

import ca.spottedleaf.moonrise.common.util.ThreadUnsafeRandom;
import ca.spottedleaf.moonrise.common.util.TickThread;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;
import weft.area.Here;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The numbers that entities with neighbouring ids get must look as independent as those of one generator. */
class TurnRandomTest {

    private static final int IDS = 1_000_000;

    @org.junit.jupiter.api.BeforeAll
    static void start() { // the generators ask the class of entities with the checks on, and that needs the registries
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    private interface Draw {
        double next(Turn turn);
    }

    @Test
    void firstDrawsAreUniform() {
        this.uniform("first", turn -> turn.random.nextDouble());
        this.uniform("first float", turn -> turn.random.nextFloat());
        this.uniform("bounded, power of two", turn -> (turn.random.nextInt(64) + 0.5) / 64.0);
        this.uniform("bounded", turn -> (turn.random.nextInt(800) + 0.5) / 800.0);
        this.uniform("fifth", turn -> {
            for (int i = 0; i < 4; ++i) {
                turn.random.nextInt();
            }
            return turn.random.nextDouble();
        });
    }

    /** 1000 classes: chi square has mean 999 and standard deviation 44.7. The seeds are fixed, so the result is too. */
    private void uniform(final String name, final Draw draw) {
        for (final long tickSeed : new long[] {0L, 1L, 0x123456789ABCDEFL}) {
            final int classes = name.contains("two") ? 64 : name.equals("bounded") ? 800 : 1000;
            final int[] counts = new int[classes];
            final Turn turn = new Turn();
            for (int id = 0; id < IDS; ++id) {
                turn.seed(tickSeed, id);
                ++counts[(int)(draw.next(turn) * classes)];
            }
            double chi = 0.0;
            final double expected = (double)IDS / classes;
            for (final int count : counts) {
                chi += (count - expected) * (count - expected) / expected;
            }
            final double deviations = (chi - (classes - 1)) / Math.sqrt(2.0 * (classes - 1));
            assertTrue(Math.abs(deviations) < 4.5, name + ", seed " + tickSeed + ": " + deviations + " standard deviations");
        }
    }

    @Test
    void neighboursAndTicksAreIndependent() {
        // the same entity in the next tick, the next entity in the same tick, and the second number of the same turn
        final Turn a = new Turn();
        final Turn b = new Turn();
        for (int kind = 0; kind < 4; ++kind) {
            double sumA = 0.0;
            double sumB = 0.0;
            double sumAB = 0.0;
            final int[][] pairs = new int[16][16];
            for (int id = 0; id < IDS; ++id) {
                a.seed(99L, id);
                final double first = a.random.nextDouble();
                final double second;
                if (kind == 2) {
                    second = a.random.nextDouble();
                } else {
                    b.seed(kind == 1 ? 100L : 99L, kind == 0 ? id + 1 : kind == 3 ? id + 2 : id);
                    second = b.random.nextDouble();
                }
                sumA += first;
                sumB += second;
                sumAB += first * second;
                ++pairs[(int)(first * 16.0)][(int)(second * 16.0)];
            }
            final double covariance = sumAB / IDS - sumA / IDS * (sumB / IDS);
            final double correlation = covariance * 12.0; // the variance of a uniform number is 1/12
            assertTrue(Math.abs(correlation) < 4.5 / Math.sqrt(IDS), "kind " + kind + ": correlation " + correlation);
            double chi = 0.0;
            final double expected = IDS / 256.0;
            for (final int[] row : pairs) {
                for (final int count : row) {
                    chi += (count - expected) * (count - expected) / expected;
                }
            }
            assertTrue(Math.abs((chi - 255.0) / Math.sqrt(510.0)) < 4.5, "kind " + kind + ": chi square " + chi);
        }
    }

    @Test
    void gaussiansHaveTheRightShape() {
        final Turn turn = new Turn();
        double sum = 0.0;
        double squares = 0.0;
        double fourth = 0.0;
        for (int id = 0; id < IDS; ++id) {
            turn.seed(7L, id);
            final double value = turn.random.nextGaussian();
            sum += value;
            squares += value * value;
            fourth += value * value * value * value;
        }
        assertEquals(0.0, sum / IDS, 0.0045);
        assertEquals(1.0, squares / IDS, 0.0064);
        assertEquals(3.0, fourth / IDS, 0.045);
    }

    @Test
    void sharedGeneratorsUseTheTurnOfTheirThread() throws InterruptedException {
        assumeTrue(Turns.ANY, "needs -Dweft.entityRandom=true or -Dweft.areas=true");
        final TurnRandom shared = new TurnRandom(1L);
        final Turn same = new Turn();
        same.seed(3L, 4);
        final int outside = new ThreadUnsafeRandom(1L).nextInt();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Turns.useOwnRandom(true);
        final Thread ticking = new TickThread(() -> {
            final Turn turn = Here.now().turn;
            turn.seed(3L, 4);
            turn.ownRandom = true;
            assertEquals(same.random.nextInt(), shared.nextInt());
            assertEquals(same.random.nextGaussian(), shared.nextGaussian());
            assertEquals(same.random.nextLong(), shared.nextLong());
            turn.end();
            assertEquals(outside, shared.nextInt(), "between two turns the generator gives its own numbers");
        }, "test main");
        ticking.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        ticking.start();
        ticking.join();
        Turns.useOwnRandom(false);
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    /** What the workers that make chunks do with the animals of new land, while the server thread makes entities as well. */
    @Test
    void threadsThatTickNothingHaveNumbersOfTheirOwn() throws InterruptedException {
        final int each = 200_000;
        final TurnRandom shared = new TurnRandom(5L);
        final Set<UUID> ids = new HashSet<>();
        final UUID[][] made = new UUID[4][each];
        final CountDownLatch together = new CountDownLatch(made.length);
        final Thread[] threads = new Thread[made.length];
        for (int t = 0; t < threads.length; ++t) {
            final UUID[] mine = made[t];
            final Runnable work = () -> {
                together.countDown();
                while (together.getCount() != 0L) {
                    Thread.onSpinWait();
                }
                for (int i = 0; i < each; ++i) {
                    mine[i] = Mth.createInsecureUUID(shared);
                }
            };
            threads[t] = t == 0 ? new TickThread(work, "test main") : new Thread(work, "test worker " + t);
            threads[t].start();
        }
        for (final Thread thread : threads) {
            thread.join();
        }
        for (final UUID[] some : made) {
            for (final UUID id : some) {
                assertTrue(ids.add(id), "two entities with the id " + id);
            }
        }
        final ThreadUnsafeRandom alone = new ThreadUnsafeRandom(5L);
        for (int i = 0; i < each; ++i) {
            assertEquals(Mth.createInsecureUUID(alone), made[0][i], "the workers took numbers from the server thread");
        }
    }

    /** The reward of an advancement does {@code random reset} and {@code random value} in the middle of a turn: the numbers are those of the sequence, as on Paper. What a mob drops takes those of its turn. */
    @Test
    void aCommandInATurnTakesTheNamedSequence() throws Exception {
        assumeTrue(Turns.ANY, "needs -Dweft.entityRandom=true or -Dweft.areas=true");
        final net.minecraft.resources.ResourceLocation name = net.minecraft.resources.ResourceLocation.parse("pk:r");
        final net.minecraft.world.RandomSequences sequences = new net.minecraft.world.RandomSequences(5L);
        final java.lang.reflect.Field running = net.minecraft.commands.Commands.class.getDeclaredField("CURRENT_EXECUTION_CONTEXT");
        running.setAccessible(true);
        @SuppressWarnings("unchecked") final ThreadLocal<Object> command = (ThreadLocal<Object>)running.get(null);
        final java.lang.reflect.Field shared = weft.state.Shared.class.getDeclaredField("shared");
        shared.setAccessible(true);
        sequences.reset(name);
        final int[] expected = new int[20]; // nothing runs beside it, as at the start of the server
        for (int i = 0; i < expected.length; ++i) {
            expected[i] = sequences.get(name).nextInt(1000);
        }
        final Turn same = new Turn();
        same.seed(3L, 4);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Turns.useOwnRandom(true);
        shared.setBoolean(null, true);
        final Thread ticking = new TickThread(() -> {
            final Turn turn = Here.now().turn;
            turn.seed(3L, 4);
            turn.ownRandom = true;
            command.set(org.mockito.Mockito.mock(net.minecraft.commands.execution.ExecutionContext.class));
            sequences.reset(name);
            for (final int number : expected) {
                assertEquals(number, sequences.get(name).nextInt(1000));
            }
            command.remove();
            assertEquals(same.random.nextInt(1000), sequences.get(name).nextInt(1000), "outside of a command it is the turn");
            turn.end();
        }, "test main");
        ticking.setUncaughtExceptionHandler((thread, thrown) -> failure.set(thrown));
        try {
            ticking.start();
            ticking.join();
        } finally {
            shared.setBoolean(null, false);
            Turns.useOwnRandom(false);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }
}
