package weft.state;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.CommandStorage;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Loot tables can copy from the storage of /data. Several areas ask it while the server thread runs a command for one of them that puts something in. */
class CommandStorageTest {

    @TempDir
    private Path folder;

    @Test
    void whatIsThereIsFoundWhileACommandPutsSomethingElseIn() throws InterruptedException {
        final ResourceLocation known = ResourceLocation.fromNamespaceAndPath("weft", "known");
        final CompoundTag tag = new CompoundTag();
        tag.putInt("value", 7);
        final AtomicInteger missed = new AtomicInteger();
        long looks = 0L;
        for (int round = 0; round < 60; ++round) {
            final CommandStorage storage = new CommandStorage(new DimensionDataStorage(this.folder, null, null));
            storage.set(known, tag);
            final AtomicBoolean over = new AtomicBoolean();
            final long[] looked = new long[2];
            final Thread[] areas = new Thread[2];
            for (int i = 0; i < areas.length; ++i) {
                final int own = i;
                areas[i] = new Thread(() -> {
                    while (!over.get()) {
                        ++looked[own];
                        if (storage.get(known).getInt("value") != 7) {
                            missed.incrementAndGet();
                        }
                    }
                });
                areas[i].start();
            }
            for (int i = 0; i < 20_000; ++i) {
                storage.set(ResourceLocation.fromNamespaceAndPath("weft", "k" + i), tag);
            }
            over.set(true);
            for (final Thread area : areas) {
                area.join();
            }
            looks += looked[0] + looked[1];
        }
        assertTrue(looks > 1000L, "only " + looks);
        assertEquals(0, missed.get(), "of " + looks);
    }
}
