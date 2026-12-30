package weft.worldgen;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * All blocks of a chunk while its terrain is made, one byte each (see {@link States}), column by column. The noise says where there is solid ground, a fluid or nothing, the ground step
 * makes blocks of it, and the sections of the chunk are written once at the end.
 *
 * <p>What the game sees in the order of the writes goes to the chunk at once: the list of the blocks that tick randomly ({@link #set}, {@link #ticks}), and the marks for fluids,
 * which the ground step gives to the chunk itself. Both are the same as with Paper if that step goes through the blocks in Paper's order.</p>
 *
 * <p>One thread at a time. Not a cache: nothing in it outlives the chunk.</p>
 */
public final class Cells {

    /** What a state is, bits of {@link #kinds}. */
    public static final int NOT_AIR = 1;
    /** its block ticks randomly */
    public static final int TICKS = 4;
    /** has a fluid in it, water in leaves too */
    public static final int FLUID = 8;
    /** may not be carved */
    public static final int UNCARVABLE = 16;

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final ThreadLocal<@Nullable Cells> SPARE = new ThreadLocal<>();

    public final int minY;
    public final int height;
    /** The number of the block at {@link #at}. Whoever writes here himself also takes care of {@link #changed} and {@link #ticks}. */
    public final byte[] ids;
    /** The height above the highest block that the noise has in a column, solid or fluid, counted from {@link #minY}, 0 if there is none. Index x + z * 16. Later steps leave it as it is. */
    public final int[] surface = new int[256];
    /** A bit per block, index as in {@link #ids}: a fluid of the noise that has to flow when the chunk is there. */
    public final long[] updates;
    /** Bits per number, for all numbers below {@link #known}. Asked anew for each chunk, because a reload may change the tags. */
    public final byte[] kinds = new byte[256];

    private final boolean[] changed;
    private final int[] numbers = new int[256];
    private final int[] order = new int[256];
    private int known;
    private States states;
    private ChunkAccess chunk;
    private boolean clean; // all air
    private boolean flows; // something is in updates

    private Cells(final int minY, final int height) {
        this.minY = minY;
        this.height = height;
        this.ids = new byte[256 * height];
        this.changed = new boolean[height >> 4];
        this.updates = new long[256 * height + 63 >> 6];
        this.clean = true;
    }

    /** All air. Give it back with {@link #give}. */
    static Cells take(final ChunkAccess chunk, final States states) {
        Cells cells = SPARE.get();
        SPARE.set(null);
        if (cells == null || cells.minY != chunk.getMinY() || cells.height != chunk.getHeight()) {
            cells = new Cells(chunk.getMinY(), chunk.getHeight());
        }
        cells.chunk = chunk;
        cells.states = states;
        cells.known = 0;
        cells.learn();
        cells.clear();
        return cells;
    }

    void give() {
        this.chunk = null;
        this.states = null;
        SPARE.set(this);
    }

    void clear() {
        if (!this.clean) {
            Arrays.fill(this.ids, (byte)0);
        }
        this.clean = false; // whoever has it writes to it
        Arrays.fill(this.surface, 0);
        if (this.flows) {
            Arrays.fill(this.updates, 0L);
            this.flows = false;
        }
        Arrays.fill(this.changed, false);
    }

    private void learn() {
        for (final int count = this.states.count(); this.known < count; ++this.known) {
            final BlockState state = this.states.state(this.known);
            this.kinds[this.known] = state == null ? NOT_AIR : (byte)((state.isAir() ? 0 : NOT_AIR) | (state.isRandomlyTicking() ? TICKS : 0)
                | (state.getFluidState().isEmpty() ? 0 : FLUID) | (state.is(BlockTags.UNCARVABLE) ? UNCARVABLE : 0));
        }
    }

    /** The number of a state, for code that does not know it from the time when the world was loaded. {@link States#FULL} if there are too many. */
    public int id(final BlockState state) {
        final int id = this.states.id(state);
        if (id >= this.known) {
            this.learn();
        }
        return id;
    }

    /** The bits of a number that another thread or a step may have made a moment ago. */
    public int kind(final int id) {
        if (id >= this.known) {
            this.learn();
        }
        return this.kinds[id];
    }

    /** x and z from 0 to 15, y in the world. A column is in one piece, from below. */
    public int at(final int x, final int y, final int z) {
        return (z << 4 | x) * this.height + y - this.minY;
    }

    public int get(final int x, final int y, final int z) {
        return this.ids[this.at(x, y, z)] & 255;
    }

    /** Null for solid ground that is not a block yet. */
    public @Nullable BlockState state(final int x, final int y, final int z) {
        return this.states.state(this.get(x, y, z));
    }

    /** The state of a number, null for solid ground. */
    public @Nullable BlockState state(final int id) {
        return this.states.state(id);
    }

    /** What {@code LevelChunkSection.setBlockState} does: the block and the list of ticking blocks. */
    public void set(final int x, final int y, final int z, final int id) {
        final int at = this.at(x, y, z);
        final int old = this.ids[at] & 255;
        if (old == id) {
            return;
        }
        this.ids[at] = (byte)id;
        final int up = y - this.minY;
        this.changed[up >> 4] = true;
        final int kind = this.kind(id);
        final int different = this.kinds[old] ^ kind;
        if ((different & TICKS) != 0) {
            final var ticking = this.chunk.getSections()[up >> 4].moonrise$getTickingBlockList();
            final short position = (short)((up & 15) << 8 | z << 4 | x);
            if ((kind & TICKS) != 0) {
                ticking.add(position);
            } else {
                ticking.remove(position);
            }
        }
    }

    /** The noise says that this fluid flows, index as in {@link #ids}. */
    public void update(final int at) {
        this.updates[at >> 6] |= 1L << at;
        this.flows = true;
    }

    /** Whether any fluid flows between two places of a column, the first one included. */
    public boolean updates(final int from, final int to) {
        if (!this.flows) {
            return false;
        }
        final int first = from >> 6;
        final int last = to - 1 >> 6;
        final long low = -1L << from;
        final long high = -1L >>> -to;
        if (first == last) {
            return (this.updates[first] & low & high) != 0L;
        }
        if ((this.updates[first] & low | this.updates[last] & high) != 0L) {
            return true;
        }
        for (int i = first + 1; i < last; ++i) {
            if (this.updates[i] != 0L) {
                return true;
            }
        }
        return false;
    }

    public boolean updates(final int at) {
        return (this.updates[at >> 6] >>> at & 1L) != 0L;
    }

    /** For blocks that were written into {@link #ids}: this one ticks randomly. In the order in which Paper sets them. */
    public void ticks(final int x, final int y, final int z) {
        final int up = y - this.minY;
        this.chunk.getSections()[up >> 4].moonrise$getTickingBlockList().add((short)((up & 15) << 8 | z << 4 | x));
    }

    /** For blocks that were written into {@link #ids}: the sections from one height to the other, both in the world, get new blocks. */
    public void changed(final int fromY, final int toY) {
        for (int section = fromY - this.minY >> 4; section <= toY - this.minY >> 4; ++section) {
            this.changed[section] = true;
        }
    }

    /** Writes the sections that have changed. The heights are taken from them afterwards, see {@link weft.worldgen.ground.Heights}. */
    void write() {
        final LevelChunkSection[] sections = this.chunk.getSections();
        for (int i = 0; i < sections.length; ++i) {
            if (this.changed[i]) {
                this.changed[i] = false;
                this.write(sections[i], i << 4);
            }
        }
    }

    private void write(final LevelChunkSection section, final int from) {
        final byte[] ids = this.ids;
        final int[] numbers = this.numbers;
        final int[] order = this.order;
        int count = 0;
        for (int column = 0, start = from; column < 256; ++column, start += this.height) {
            final long low = (long)LONGS.get(ids, start);
            if (low == (long)LONGS.get(ids, start + 8) && low == Long.rotateLeft(low, 8)) { // sixteen times the same
                final int id = (int)low & 255;
                if (numbers[id] == 0) {
                    order[count++] = id;
                }
                numbers[id] += 16;
                continue;
            }
            for (int y = 0; y < 16; ++y) {
                final int id = ids[start + y] & 255;
                if (numbers[id]++ == 0) {
                    order[count++] = id;
                }
            }
        }
        section.weft$fill(ids, from, this.height, this.states.all(), order, count, numbers);
        for (int i = 0; i < count; ++i) {
            numbers[order[i]] = 0;
        }
    }

    /**
     * Writes the blocks of a section in the order of a {@code SimpleBitStorage}, whose longs are all 0.
     *
     * @param palette what is written for a number
     */
    public static void pack(final byte[] ids, final int from, final int stride, final int[] palette, final long[] raw, final int bits) {
        if (bits != 4) {
            final int perLong = 64 / bits;
            for (int word = 0, i = 0; i < 4096; ++word) {
                long packed = 0L;
                for (int j = 0; j < perLong && i < 4096; ++j, ++i) {
                    packed |= (long)palette[ids[from + (i & 255) * stride + (i >> 8)] & 255] << j * bits;
                }
                raw[word] = packed;
            }
            return;
        }
        // up to 16 states, nearly all sections: a long is a row of 16 blocks along x
        for (int column = 0, start = from; column < 256; ++column, start += stride) {
            final int row = column >> 4;
            final int shift = (column & 15) << 2;
            final long low = (long)LONGS.get(ids, start);
            if (low == (long)LONGS.get(ids, start + 8) && low == Long.rotateLeft(low, 8)) {
                final long id = (long)palette[(int)low & 255] << shift;
                if (id != 0L) {
                    for (int word = row; word < 256; word += 16) {
                        raw[word] |= id;
                    }
                }
                continue;
            }
            for (int y = 0; y < 16; ++y) {
                raw[y << 4 | row] |= (long)palette[ids[start + y] & 255] << shift;
            }
        }
    }
}
