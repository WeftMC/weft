package weft.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
        assumeTrue(weft.Switch.of("savegate", true).on());
        final List<SaveFlow.Load> loads = new ArrayList<>();
        SaveFlow.unloaded(1000, 1_000_000L); // quick ones
        int last = Integer.MAX_VALUE;
        while (!SaveFlow.full()) {
            final int now = unloads(1500, 50);
            assertTrue(now > 0 && now <= last);
            last = now;
            loads.add(SaveFlow.load(tag(1 << 20)));
        }
        assertTrue(SaveFlow.bytes() <= SaveFlow.MOST + (2 << 20));
        assertEquals(0, unloads(1500, 50));
        SaveFlow.Load.gone(loads.removeLast());
        assertFalse(SaveFlow.full());
        assertTrue(unloads(1500, 50) > 0);
        loads.forEach(SaveFlow.Load::gone);
    }

    @Test
    void asManyAsThereIsTimeFor() {
        assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 1_000_000L); // 1 ms for each
        }
        assertEquals(50, unloads(1500, 50), "what Paper does at least");
        assertEquals(20, unloads(20, 50));
        final int bytes = (int) (1L + SaveFlow.MOST / (160L << 10)); // with less than 3 GB the bytes on the way allow fewer: 205 with 1 GB
        assertEquals(Math.min(300, bytes), unloads(1500, 300), "as the configuration says");
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 20_000_000L); // longer than there is time in a tick
        }
        assertEquals(1, unloads(1500, 0));
        assertEquals(0, unloads(0, 0));
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 20_000L);
        }
        final int now = unloads(1500, 50);
        assertTrue(now > 100 && now < 400, () -> now + " chunks of 20 microseconds in 5 ms");
    }

    private static int unloads(final int paper, final int least) {
        return SaveFlow.unloads(new SaveFlow.Queue(), paper * 20, paper, least);
    }

    /** What one tick after the other does with a queue that so many chunks come into, always so many ticks' worth at once, 50 microseconds for each that goes. */
    private static int waiting(final SaveFlow.Queue queue, int waiting, final int come, final int burst, final int ticks) {
        for (int i = 0; i < ticks; ++i) {
            waiting += i % burst == 0 ? come * burst : 0;
            if (waiting == 0) {
                queue.empty();
                continue;
            }
            waiting -= Math.min(waiting, SaveFlow.unloads(queue, waiting, Math.max(50, waiting / 20), 50));
        }
        return waiting;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 30}) // one after the other, and in bursts: then fewer wait in most ticks than in the one before
    void asManyGoAsComeInTheLongRun(final int burst) {
        assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        final int soon = waiting(queue, 0, 400, burst, 1_000); // 100 of them in 5 ms
        final int late = waiting(queue, soon, 400, burst, 20_000);
        assertTrue(soon < 25_000 && late < 25_000, () -> soon + " chunks wait after 1000 ticks, " + late + " after 21000"); // 8000 with what Paper does
        assertEquals(0, waiting(queue, late, 0, 1, 5_000), "none is left when no more come");
    }

    @ParameterizedTest
    @CsvSource({"1, 103", "60, 230"}) // Paper: 2205 in the first tick
    void whoLeavesDoesNotTakeMuchMoreTime(final int ticks, final int most) {
        assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 50_000L);
        }
        final SaveFlow.Queue queue = new SaveFlow.Queue();
        int waiting = 0;
        for (int i = 0; i < 1_500; ++i) {
            waiting += i < ticks ? 44_100 / ticks : 0; // the land of a hundred players
            if (waiting == 0) {
                return;
            }
            final int now = SaveFlow.unloads(queue, waiting, Math.max(50, waiting / 20), 50);
            assertTrue(now <= most, () -> now + " chunks in a tick");
            waiting -= Math.min(waiting, now);
        }
        final int left = waiting;
        assertEquals(0, left, "after 75 seconds");
    }

    @Test
    void whatCanNotBeMadeIsSavedAgain() {
        final List<String> calls = new ArrayList<>();
        final ca.spottedleaf.concurrentutil.completable.Completable<CompoundTag> completable = new ca.spottedleaf.concurrentutil.completable.Completable<>();
        final SaveFlow.Load load = SaveFlow.load(tag(100));
        // without a chunk there is nothing to make the data from
        final SaveFlow.Pack pack = new SaveFlow.Pack(null, null, null, load, completable, thrown -> calls.add(completable.isDone() ? "too late" : "has to be saved"));
        pack.run();
        assertEquals(List.of("has to be saved"), calls);
        assertTrue(completable.isDone());
        assertEquals(0L, SaveFlow.bytes());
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
