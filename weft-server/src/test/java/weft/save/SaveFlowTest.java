package weft.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SaveFlowTest {

    private static CompoundTag tag(final int bytes) {
        final CompoundTag tag = new CompoundTag();
        tag.putByteArray("a", new byte[bytes]);
        return tag;
    }

    @Test
    void whatIsWrittenIsGoneOnce() {
        final long before = SaveFlow.bytes();
        final SaveFlow.Load first = SaveFlow.load(tag(5000)).after(null);
        final SaveFlow.Load second = SaveFlow.load(tag(7000)).after(first);
        assertTrue(SaveFlow.bytes() - before >= 12000);
        SaveFlow.Load.gone(second);
        assertEquals(before, SaveFlow.bytes());
        SaveFlow.Load.gone(second);
        SaveFlow.Load.gone(first);
        assertEquals(before, SaveFlow.bytes());
        SaveFlow.Load.gone(null);
    }

    @Test
    void noUnloadsWhileTooMuchIsOnTheWay() {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then, and it is never full
        final List<SaveFlow.Load> loads = new ArrayList<>();
        SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1_000_000L); // quick ones
        int last = Integer.MAX_VALUE;
        while (!SaveFlow.full()) {
            final int now = unloads(1500);
            assertTrue(now > 0 && now <= last);
            last = now;
            loads.add(SaveFlow.load(tag(1 << 20)));
        }
        assertTrue(SaveFlow.bytes() <= SaveFlow.MOST + (2 << 20));
        assertEquals(0, unloads(1500));
        SaveFlow.Load.gone(loads.removeLast());
        assertFalse(SaveFlow.full());
        assertTrue(unloads(1500) > 0);
        loads.forEach(SaveFlow.Load::gone);
    }

    @Test
    void asManyAsThereIsTimeFor() {
        org.junit.jupiter.api.Assumptions.assumeFalse("false".equals(System.getProperty("weft.all"))); // there is nothing to see then, and it is never full
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 1_000_000L); // 1 ms for each
        }
        assertEquals(50, unloads(1500), "what Paper does at least");
        assertEquals(20, unloads(20));
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 20_000L);
        }
        final int now = unloads(1500);
        assertTrue(now > 100 && now < 400, () -> now + " chunks of 20 microseconds in 5 ms");
    }

    private static int unloads(final int paper) {
        return SaveFlow.unloads(new SaveFlow.Queue(), paper * 20, paper);
    }

    /** One tick of a level in which so many wait. 50 microseconds for each that goes. */
    private static int tick(final SaveFlow.Queue queue, final int waiting) {
        final int now = Math.min(waiting, SaveFlow.unloads(queue, waiting, Math.max(50, waiting / 20)));
        SaveFlow.unloaded(queue, now, now * 50_000L);
        return now;
    }

    /** What one tick after the other does with a queue that so many chunks come into. */
    private static int waiting(final SaveFlow.Queue queue, int waiting, final int come, final int ticks) {
        for (int i = 0; i < ticks; ++i) {
            waiting += come;
            if (waiting == 0) {
                queue.empty();
                continue;
            }
            waiting -= tick(queue, waiting);
        }
        return waiting;
    }

    @Test
    void asManyGoAsComeInTheLongRun() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        final int soon = waiting(queue, 0, 400, 1_000); // 100 of them in 5 ms
        final int late = waiting(queue, soon, 400, 20_000);
        assertTrue(soon < 50_000 && late < 50_000, () -> soon + " chunks wait after 1000 ticks, " + late + " after 21000");
        assertEquals(0, waiting(queue, late, 0, 5_000), "none is left when no more come");
    }

    /** @param rest of so many ticks chunks come only in the last one, 300 for each tick in the mean, and 100 go in 5 ms */
    private static void doNotPileUp(final int rest, final int most, final int atTheEnd) {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        final java.util.SplittableRandom random = new java.util.SplittableRandom(3L);
        int waiting = 0;
        int highest = 0;
        for (int i = 1; i <= 20_000; ++i) {
            waiting += i % rest == 0 ? random.nextInt(600 * rest) : 0;
            highest = Math.max(highest, waiting);
            if (waiting == 0) {
                queue.empty();
            } else {
                waiting -= tick(queue, waiting);
            }
        }
        final int all = highest;
        final int end = waiting;
        assertTrue(all < most && end < atTheEnd, () -> all + " chunks wait at most, " + end + " after 20000 ticks");
    }

    /** Chunks are loaded in groups: in every other tick none comes and the queue gets shorter, although it gets longer all the time. */
    @Test
    void whatComesInBurstsDoesNotPileUp() {
        doNotPileUp(2, 20_000, 12_000); // Paper has 6,000
    }

    /** A plugin that takes a whole region, waits until it is done with it, and takes the next one. */
    @Test
    void whatComesInWavesDoesNotPileUp() {
        doNotPileUp(100, 160_000, 80_000); // 60,000 come at once at most
    }

    /** Many at once, and again before the long run says anything: 400 for each tick in the mean, and 100 go in 5 ms. */
    @ParameterizedTest
    @CsvSource({"1, 25000", "8, 25000", "30, 50000", "60, 70000"}) // with what Paper does 8000, 10000, 15000 and 25000
    void burstsDoNotPileUpInTheFirstMinute(final int burst, final int most) {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        int waiting = 0;
        int highest = 0;
        for (int i = 0; i < 20_000; ++i) {
            waiting += i % burst == 0 ? 400 * burst : 0;
            highest = Math.max(highest, waiting);
            if (waiting == 0) {
                queue.empty();
            } else {
                waiting -= tick(queue, waiting);
            }
        }
        final int all = highest;
        assertTrue(all < most, () -> all + " chunks wait at most, in bursts of " + 400 * burst);
        assertEquals(0, waiting(queue, waiting, 0, 5_000), "none is left when no more come");
    }

    @Test
    void whoLeavesAtOnceDoesNotTakeMoreTime() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(new SaveFlow.Queue(), 1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        int waiting = 0;
        for (int i = 0; i < 300; ++i) {
            waiting += i == 0 ? 44_100 : 0; // the land of a hundred players
            final int now = tick(queue, waiting);
            assertTrue(now <= 103, () -> now + " chunks in a tick");
            waiting -= now;
        }
    }

    @Test
    void whatCanNotBeMadeIsSavedAgain() {
        final long before = SaveFlow.bytes();
        final List<String> calls = new ArrayList<>();
        final ca.spottedleaf.concurrentutil.completable.CallbackCompletable<CompoundTag> completable = new ca.spottedleaf.concurrentutil.completable.CallbackCompletable<>();
        completable.addAsynchronousWaiter((data, thrown) -> calls.add(thrown == null ? "written" : "given up"));
        final SaveFlow.Load load = SaveFlow.load(tag(100));
        // without a chunk there is nothing to make the data from
        final SaveFlow.Pack pack = new SaveFlow.Pack(null, null, null, load, completable, data -> calls.add("then " + data), () -> calls.add("has to be saved"));
        pack.run();
        assertEquals(List.of("has to be saved", "given up", "then null"), calls);
        SaveFlow.Load.gone(load); // by the task of the file
        assertEquals(before, SaveFlow.bytes());
    }

    @Test
    void aChunkThatWasNotWrittenIsUnsaved() throws ReflectiveOperationException {
        final net.minecraft.world.level.chunk.ProtoChunk chunk = weft.entity.Unsafely.allocate(net.minecraft.world.level.chunk.ProtoChunk.class);
        weft.entity.Unsafely.set(net.minecraft.world.level.chunk.ChunkAccess.class, "persistentDataContainer", chunk, new org.bukkit.craftbukkit.persistence.DirtyCraftPersistentDataContainer(new org.bukkit.craftbukkit.persistence.CraftPersistentDataTypeRegistry()));
        chunk.markUnsaved();
        chunk.tryMarkSaved();
        assertFalse(chunk.isUnsaved());
        chunk.weft$notWritten();
        assertTrue(chunk.isUnsaved());
    }
}
