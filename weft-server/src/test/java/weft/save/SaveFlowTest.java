package weft.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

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
            final int now = SaveFlow.unloads(1500, 50);
            assertTrue(now > 0 && now <= last);
            last = now;
            loads.add(SaveFlow.load(tag(1 << 20)));
        }
        assertTrue(SaveFlow.bytes() <= SaveFlow.MOST + (2 << 20));
        assertEquals(0, SaveFlow.unloads(1500, 50));
        SaveFlow.Load.gone(loads.removeLast());
        assertFalse(SaveFlow.full());
        assertTrue(SaveFlow.unloads(1500, 50) > 0);
        loads.forEach(SaveFlow.Load::gone);
    }

    @Test
    void asManyAsThereIsTimeFor() {
        assumeTrue(weft.Switch.of("savegate", true).on());
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 1_000_000L); // 1 ms for each
        }
        assertEquals(50, SaveFlow.unloads(1500, 50), "what Paper does at least");
        assertEquals(20, SaveFlow.unloads(20, 50));
        assertEquals(300, SaveFlow.unloads(1500, 300), "as the configuration says");
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 20_000_000L); // longer than there is time in a tick
        }
        assertEquals(1, SaveFlow.unloads(1500, 0));
        assertEquals(0, SaveFlow.unloads(0, 0));
        for (int i = 0; i < 40; ++i) {
            SaveFlow.unloaded(1000, 1000L * 20_000L);
        }
        final int now = SaveFlow.unloads(1500, 50);
        assertTrue(now > 100 && now < 400, () -> now + " chunks of 20 microseconds in 5 ms");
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
