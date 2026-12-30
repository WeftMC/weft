package weft.engine;

import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor;
import ca.spottedleaf.concurrentutil.executor.thread.PrioritisedQueueExecutorThread;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A task that gets another order leaves the queue for a moment. A worker that looks just then sleeps, and nobody tells it when the task is back: "save-all flush" waited for such a one until the watchdog came. */
class LostTaskTest {

    @Test
    void aTaskThatNobodyTellsOfIsFound() throws InterruptedException {
        final AtomicInteger there = new AtomicInteger();
        final AtomicInteger ran = new AtomicInteger();
        final AtomicInteger parked = new AtomicInteger();
        final AtomicBoolean asked = new AtomicBoolean();
        final PrioritisedQueueExecutorThread[] worker = new PrioritisedQueueExecutorThread[1];
        final PrioritisedExecutor queue = Mockito.mock(PrioritisedExecutor.class, Mockito.withSettings().stubOnly());
        Mockito.when(queue.executeTask()).thenAnswer(call -> {
            asked.set(true);
            if (there.get() == 0) {
                return false;
            }
            there.decrementAndGet();
            if (worker[0].notifyTasks()) {
                parked.incrementAndGet(); // whoever adds a task now thinks that he has woken it
            }
            ran.incrementAndGet();
            return true;
        });
        worker[0] = new PrioritisedQueueExecutorThread(queue, 100_000L);
        worker[0].setDaemon(true);
        worker[0].start();
        final int tasks = 10;
        for (int i = 1; i <= tasks; ++i) {
            final long begin = System.nanoTime();
            while (!(asked.get() && LockSupport.getBlocker(worker[0]) instanceof final String blocker && blocker.equals("Waiting on tasks")) && System.nanoTime() - begin < 10_000_000_000L) {
                Thread.sleep(1L);
            }
            there.incrementAndGet(); // it sleeps, and nobody calls notifyTasks
            while (ran.get() < i && System.nanoTime() - begin < 10_000_000_000L) {
                Thread.sleep(1L);
            }
            assertEquals(i, ran.get(), "the task lies there and the worker sleeps");
        }
        assertEquals(0, parked.get(), "no task runs while the flag says that the thread sleeps");
        worker[0].close(false, false);
        worker[0].notifyTasks();
        worker[0].join(10_000L);
        assertTrue(!worker[0].isAlive(), "it does not end");
    }
}
