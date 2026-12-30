package weft.save;

import ca.spottedleaf.concurrentutil.completable.CallbackCompletable;
import ca.spottedleaf.concurrentutil.executor.PrioritisedExecutor;
import ca.spottedleaf.moonrise.common.util.TickThread;
import com.mojang.logging.LogUtils;
import java.lang.invoke.VarHandle;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import weft.Switch;
import weft.world.LentSection;

/**
 * The way of a chunk to its file. When many players leave at once, all the chunks around them go at once, and in Paper nothing asks whether the
 * threads that write can follow: tens of thousands of chunks wait as copies, as NBT and as both, until the heap is full.
 *
 * <p>Here a chunk that is unloaded is written once ({@link #once}; Paper gives the same data to the file twice), the thread that makes the NBT also packs it, so
 * that no finished NBT waits for it, what the NBT was made of is dropped at once ({@link Pack}), and {@link #unloads} starts no more unloads while a
 * fixed number of bytes is on the way. A chunk that has to wait for its unload stays what it is, in the queue where Paper has it too: it needs no
 * more memory than before the players left, and who comes back gets it from there.</p>
 */
public final class SaveFlow {

    /**
     * The same data in the files. What differs with the gate, and only while the threads that write are behind, is when: a chunk that nobody needs is unloaded
     * some ticks later, and so is one saved that is in use. A villager without offers draws them when it is saved, so its random numbers come later then too.
     */
    private static final Switch ONCE = Switch.of("saveonce", true);
    private static final Switch ONE_GO = Switch.of("saveonego", true);
    private static final Switch GATE = Switch.of("savegate", true);

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MB = 1L << 20;
    /** The threads need some hundred chunks from one tick to the next, more than that only waits. */
    public static final long MOST = Long.getLong("weft.save.mb", Math.clamp(Runtime.getRuntime().maxMemory() / MB / 64L, 32L, 128L)) * MB;
    /** More than nearly all chunks need. Only says how many chunks are begun before the bytes are looked at again. */
    private static final long CHUNK = 160L << 10;
    /** The objects of one write that are not data. */
    private static final long TASK = 1L << 10;
    /** As many as Paper unloads at least, however long that takes. */
    private static final int LEAST = 50;
    private static final long TICK_NANOS = (long)(Double.parseDouble(System.getProperty("weft.unload.ms", "5")) * 1.0E6);
    private static final long STUCK_NANOS = TimeUnit.SECONDS.toNanos(30L);

    private static final AtomicLong BYTES = new AtomicLong();

    // main thread, like the unloads
    private static double nanosPerChunk = 50_000.0;
    private static long lastBytes;
    private static long lastMove;

    private SaveFlow() {
    }

    /** What one write holds in memory until the file has it. */
    public static final class Load {

        private static final VarHandle BYTES_LEFT = ca.spottedleaf.concurrentutil.util.ConcurrentUtil.getVarHandle(Load.class, "bytes", long.class);

        private volatile long bytes;
        /** The write of the same chunk before this one. They all go together. Under the lock of the table that has the tasks. */
        private @Nullable Load before;
        private @Nullable Thread packer;
        private PrioritisedExecutor.@Nullable PrioritisedTask pack;

        private Load(final long bytes) {
            this.bytes = bytes;
            BYTES.getAndAdd(bytes);
        }

        public Load after(final @Nullable Load before) {
            this.before = before;
            return this;
        }

        private void gone() {
            final long left = (long)BYTES_LEFT.getAndSet(this, 0L);
            if (left != 0L) {
                BYTES.getAndAdd(-left);
            }
        }

        public static void gone(final @Nullable Load last) {
            for (Load load = last; load != null; load = load.before) {
                load.gone();
            }
        }

        /** By whoever has just completed the NBT: true if this thread packs it itself in a moment. */
        public boolean packsNow(final PrioritisedExecutor.PrioritisedTask task) {
            if (this.packer != Thread.currentThread()) {
                return false;
            }
            this.pack = task;
            return true;
        }
    }

    public static Load load(final @Nullable CompoundTag tag) {
        return new Load(TASK + (tag == null ? 0L : tag.sizeInBytes()));
    }

    public static Load load(final SerializableChunkData chunk) {
        long bytes = TASK;
        for (final SerializableChunkData.SectionData section : chunk.sectionData()) {
            bytes += section.weft$bytes();
        }
        for (final long[] heights : chunk.heightmaps().values()) {
            bytes += (long)heights.length << 3;
        }
        return new Load(bytes + bytes(chunk.blockEntities()) + bytes(chunk.entities()) + chunk.structureData().sizeInBytes());
    }

    private static long bytes(final List<CompoundTag> tags) {
        long bytes = 0L;
        for (int i = 0, len = tags.size(); i < len; ++i) {
            bytes += tags.get(i).sizeInBytes();
        }
        return bytes;
    }

    /** Whether the data of an unloaded chunk is on its way already when its NBT is ready. */
    public static boolean once() {
        return ONCE.on();
    }

    /**
     * Makes the NBT of a chunk. The task that runs this is kept until the file is written, so this lets go of the chunk's data first.
     */
    public static final class Pack implements Runnable {

        private @Nullable SerializableChunkData chunk;
        private @Nullable SerializableChunkData before; // both only to compare, see LentSection.write
        private @Nullable SerializableChunkData after;
        private final Load load;
        private final CallbackCompletable<CompoundTag> completable;
        private final @Nullable Consumer<CompoundTag> then;
        private @Nullable Runnable failed;

        /** @param failed runs if the data can not be made, on any thread. Null if the chunk is unloaded */
        public Pack(
            final SerializableChunkData chunk, final @Nullable SerializableChunkData before, final @Nullable SerializableChunkData after, final Load load,
            final CallbackCompletable<CompoundTag> completable, final @Nullable Consumer<CompoundTag> then, final @Nullable Runnable failed
        ) {
            this.chunk = chunk;
            this.before = before;
            this.after = after;
            this.load = load;
            this.completable = completable;
            this.then = then;
            this.failed = failed;
        }

        @Override
        public void run() {
            final Runnable failed = this.failed;
            this.failed = null; // it knows the chunk, and this can be there for longer
            final CompoundTag data;
            try {
                data = this.write();
            } catch (final Throwable thr) {
                // Nothing is written, the file keeps what it has (MoonriseRegionFileIO.performWriteCompress), and whoever waits for the write or for the end of the unload goes on. In Paper they
                // wait for ever, and the chunk counts as saved
                LOGGER.error("Failed to make the data of a chunk, what its file has stays", thr);
                if (failed != null) {
                    failed.run();
                }
                // the write is over before the unload is: whoever wants the chunk back would get the failure instead of what the file has
                this.pass(true, () -> this.completable.completeWithThrowable(thr));
                if (this.then != null) {
                    this.then.accept(null);
                }
                return;
            }

            this.pass(ONE_GO.on() && !TickThread.isTickThread(), () -> {
                // whoever waits for the chunk gets it before it is packed
                this.completable.complete(data);
                if (this.then != null) {
                    this.then.accept(data);
                }
            });
        }

        /** @param packs whether this thread goes on with the write itself */
        private void pass(final boolean packs, final Runnable completes) {
            final Load load = this.load;
            if (packs) {
                load.packer = Thread.currentThread();
            }
            try {
                completes.run();
            } finally {
                load.packer = null;
                final PrioritisedExecutor.PrioritisedTask pack = load.pack;
                if (pack != null) {
                    load.pack = null;
                    pack.execute();
                }
            }
        }

        private CompoundTag write() {
            final SerializableChunkData chunk = this.chunk;
            final SerializableChunkData before = this.before;
            final SerializableChunkData after = this.after;
            this.chunk = null;
            this.before = null;
            this.after = null;
            return LentSection.write(chunk, before, after);
        }
    }

    public static long bytes() {
        return BYTES.get();
    }

    /** For what can also be saved later. */
    public static boolean full() {
        return GATE.on() && BYTES.get() >= MOST;
    }

    /**
     * The chunks of one level that wait for their unload. When players leave they become many at once, and the time for them stays what it is. But if more and more come, for example because a plugin
     * asks for hundreds of chunks in each tick or goes over a whole world, as many go as come, however long that takes, up to what Paper does: else they would fill the heap in the end.
     *
     * <p>They come in bursts, so one tick says nothing about that: with a look at each of them the queue got longer all the time and shorter in every other tick.</p>
     *
     * <p>What comes in the long run is known late: with 15,000 at once every 30 ticks 135,000 chunks waited after 50 seconds, and 3 GB were nearly full. So the queue itself is looked at too, see {@link #grown}.
     * The one that says more counts. Main thread only.</p>
     */
    public static final class Queue {

        /** So many were left after the last tick. */
        private int left;
        /** Since the last look: ticks, and chunks that have come, without those that somebody has taken back. */
        private int ticks;
        private int come;
        /** What had come at the last look, and at the one before. */
        private int before;
        private int beforeThat;
        /** So many have come in a tick in each of the last looks. Nothing if players have left at once. */
        private double steady;
        /** So many come in a tick in the long run, also if they come in waves. */
        private double mean;
        /** So many wait if they become fewer as slowly as {@link #FALLS} says. */
        private double most;
        /** Ticks since so many or more have waited. */
        private int since;
        private int grew;

        /** Nobody waits. */
        public void empty() {
            this.look(0);
            this.most = 0.0;
            this.since = 0;
            this.grew = 0;
        }

        /** Once in a tick. */
        private void look(final int waiting) {
            this.come += waiting - this.left;
            this.left = waiting;
            if (++this.ticks < LOOK) {
                return;
            }
            final int now = Math.max(0, this.come);
            this.steady = (double)Math.min(now, Math.min(this.before, this.beforeThat)) / LOOK;
            this.mean += ((double)now / LOOK - this.mean) * LOOK / LONG;
            this.beforeThat = this.before;
            this.before = now;
            this.ticks = 0;
            this.come = 0;
        }

        /** So many have to go in a tick, or the queue gets longer and longer. */
        private double needs() {
            return Math.max(this.steady, this.mean) * MORE;
        }

        /**
         * How many times as much as usual has to be done in this tick, because the chunks that wait do not become fewer.
         *
         * @param usual so many go in a tick with the time and the disk that there are
         */
        private double grown(final int waiting, final int paper, final double usual) {
            ++this.since;
            if (usual >= paper) {
                this.grew = Math.max(0, this.grew - 1);
            }
            if (waiting >= this.most) {
                if (this.most > 0.0 && usual * (1.0 + this.grew / GREW) < paper) { // more than Paper does would not help
                    this.grew += Math.min(this.since, AGO);
                }
                this.most = waiting;
                this.since = 0;
            } else {
                this.most -= this.most / FALLS;
                if (this.since > AGO) {
                    this.grew = Math.max(0, this.grew - 1);
                }
            }
            return 1.0 + this.grew / GREW;
        }
    }

    /** So many ticks lie between two looks at a queue. */
    private static final int LOOK = 20;
    /** The long run, in ticks. The land of a hundred players who leave at once is not more in it than what goes in the usual time. */
    private static final double LONG = 800.0;
    /** More than come, so that the queue gets shorter again. */
    private static final double MORE = 1.5;
    /** After so many ticks in which the chunks that wait have not become fewer twice as many go as usual. */
    private static final double GREW = 50.0;
    /** They become fewer if one of so many goes in each tick, so that half of them are gone after 22 seconds. */
    private static final double FALLS = 640.0;
    /** So long it is not said that they become fewer, only because no more have come. */
    private static final int AGO = 100;

    /**
     * How many chunks are unloaded in this tick.
     *
     * @param waiting how many wait
     * @param paper what Paper does: 5 % of those that wait, and at least 50
     */
    public static int unloads(final Queue queue, final int waiting, final int paper) {
        if (!GATE.on()) {
            return paper;
        }
        queue.look(waiting);
        final long bytes = BYTES.get();
        if (bytes < MOST) {
            lastBytes = bytes;
            lastMove = 0L;
            final double usual = Math.min(TICK_NANOS / nanosPerChunk, (double)MOST / CHUNK);
            final double times = Math.max(queue.needs() / usual, queue.grown(waiting, paper, usual));
            final int inTime = Math.max(LEAST, (int)Math.min(paper, TICK_NANOS * times / nanosPerChunk));
            return (int)Math.min(Math.min(paper, inTime), 1L + (long)((MOST - bytes) / CHUNK * times)); // the bytes are looked at again after each group of chunks, see full()
        }
        // the disk is behind
        final long now = System.nanoTime();
        if (bytes != lastBytes || lastMove == 0L) {
            lastBytes = bytes;
            lastMove = now;
        } else if (now - lastMove > STUCK_NANOS) {
            LOGGER.warn("{} MB of chunks wait for the disk and none was written for {} s, unloading goes on without waiting", bytes / MB, STUCK_NANOS / 1_000_000_000L);
            lastMove = now;
            return Math.min(paper, LEAST);
        }
        return 0;
    }

    public static void unloaded(final Queue queue, final int chunks, final long nanos) {
        if (chunks != 0) {
            queue.left -= chunks;
            nanosPerChunk += ((double)nanos / chunks - nanosPerChunk) * Math.min(0.5, chunks / 200.0);
        }
    }
}
