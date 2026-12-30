package weft.worldgen;

import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor.PrioritisedTask;
import ca.spottedleaf.concurrentutil.executor.queue.PrioritisedTaskQueue;
import ca.spottedleaf.concurrentutil.util.Priority;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tasks that write into areas of chunks: never two in one chunk, each once, whatever happens to its priority meanwhile. */
class FreeAreasTest {

    private static final int SIDE = 24;

    @Test
    void noChunkHasTwoAndEveryTaskRunsOnce() throws InterruptedException {
        final PrioritisedTaskQueue queue = new PrioritisedTaskQueue();
        final FreeAreas areas = new FreeAreas(queue);
        final AtomicIntegerArray inside = new AtomicIntegerArray(SIDE * SIDE);
        final AtomicReference<String> wrong = new AtomicReference<>();
        final int count = 20_000;
        final AtomicIntegerArray ran = new AtomicIntegerArray(count);
        final AtomicInteger over = new AtomicInteger();
        final AtomicBoolean stop = new AtomicBoolean();
        final List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 4; ++i) {
            final Thread worker = new Thread(() -> {
                while (!stop.get()) {
                    if (!queue.executeTask()) {
                        Thread.onSpinWait();
                    }
                }
            }, "worker " + i);
            worker.setDaemon(true);
            threads.add(worker);
        }
        threads.forEach(Thread::start);
        final AtomicIntegerArray cancelled = new AtomicIntegerArray(count);
        final List<Thread> askers = new ArrayList<>();
        for (int i = 0; i < 2; ++i) {
            final int part = i;
            final Thread asker = new Thread(() -> {
                final SplittableRandom random = new SplittableRandom(part);
                final List<PrioritisedTask> mine = new ArrayList<>();
                for (int id = part; id < count; id += 2) {
                    final int radius = random.nextInt(4);
                    final int x = radius + random.nextInt(SIDE - 2 * radius);
                    final int z = radius + random.nextInt(SIDE - 2 * radius);
                    final int number = id;
                    final PrioritisedTask task = areas.createTask(x - radius, z - radius, x + radius, z + radius, () -> {
                        for (int cx = x - radius; cx <= x + radius; ++cx) {
                            for (int cz = z - radius; cz <= z + radius; ++cz) {
                                if (inside.incrementAndGet(cx * SIDE + cz) != 1) {
                                    wrong.set("two tasks in chunk " + cx + ", " + cz);
                                }
                            }
                        }
                        Thread.yield();
                        for (int cx = x - radius; cx <= x + radius; ++cx) {
                            for (int cz = z - radius; cz <= z + radius; ++cz) {
                                inside.decrementAndGet(cx * SIDE + cz);
                            }
                        }
                        ran.incrementAndGet(number);
                        over.incrementAndGet();
                    }, priority(random), random.nextInt(1000), 0L);
                    if (!task.queue()) {
                        wrong.set("a new task could not be queued");
                    }
                    mine.add(task);
                    final int other = random.nextInt(mine.size());
                    switch (random.nextInt(8)) {
                        case 0 -> mine.get(other).setPriority(priority(random));
                        case 1 -> mine.get(other).raisePriority(Priority.HIGHER);
                        case 2 -> mine.get(other).setPrioritySubOrderStream(priority(random), random.nextInt(1000), 0L);
                        case 3 -> {
                            if (random.nextInt(4) == 0 && mine.get(other).cancel()) {
                                cancelled.incrementAndGet(part + 2 * other);
                                over.incrementAndGet();
                            }
                        }
                        default -> {
                        }
                    }
                }
            }, "asker " + i);
            askers.add(asker);
        }
        askers.forEach(Thread::start);
        for (final Thread asker : askers) {
            asker.join(60_000L);
        }
        for (final long start = System.nanoTime(); over.get() < count && System.nanoTime() - start < 20_000_000_000L; ) {
            Thread.sleep(1L);
        }
        stop.set(true);
        for (final Thread thread : threads) {
            thread.join(5_000L);
        }
        assertNull(wrong.get());
        assertEquals(count, over.get(), "some wait for ever");
        for (int i = 0; i < count; ++i) {
            assertEquals(1, ran.get(i) + cancelled.get(i), "task " + i);
        }
    }

    private static Priority priority(final SplittableRandom random) {
        return switch (random.nextInt(4)) {
            case 0 -> Priority.LOW;
            case 1 -> Priority.HIGH;
            case 2 -> Priority.BLOCKING;
            default -> Priority.NORMAL;
        };
    }

    /** One that is urgent does not wait for one that nobody has begun with. */
    @Test
    void theUrgentOneComesFirst() {
        final PrioritisedTaskQueue queue = new PrioritisedTaskQueue();
        final FreeAreas areas = new FreeAreas(queue);
        final List<String> ran = new ArrayList<>();
        areas.createTask(0, 0, 2, 2, () -> ran.add("first"), Priority.NORMAL, 0L, 0L).queue();
        areas.createTask(1, 1, 3, 3, () -> ran.add("urgent"), Priority.BLOCKING, 1L, 0L).queue();
        areas.createTask(8, 8, 9, 9, () -> ran.add("beside"), Priority.NORMAL, 2L, 0L).queue();
        while (queue.executeTask()) {
        }
        assertEquals("urgent", ran.getFirst());
        assertEquals(3, ran.size());
        assertTrue(ran.contains("first") && ran.contains("beside"));
    }

    /** Whoever fails gives his chunks back all the same. */
    @Test
    void oneThatThrowsLeavesItsChunks() {
        final PrioritisedTaskQueue queue = new PrioritisedTaskQueue();
        final FreeAreas areas = new FreeAreas(queue);
        final List<String> ran = new ArrayList<>();
        areas.createTask(0, 0, 0, 0, () -> {
            throw new IllegalStateException("on purpose");
        }, Priority.NORMAL, 0L, 0L).queue();
        final PrioritisedTask next = areas.createTask(0, 0, 0, 0, () -> ran.add("next"), Priority.NORMAL, 1L, 0L);
        next.queue();
        boolean more = true;
        while (more) {
            try {
                more = queue.executeTask();
            } catch (final IllegalStateException expected) {
                // Paper's threads log it and go on
            }
        }
        assertEquals(List.of("next"), ran);
        assertFalse(next.cancel(), "it has run");
    }
}
