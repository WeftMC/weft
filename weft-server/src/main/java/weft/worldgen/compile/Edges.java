package weft.worldgen.compile;

import org.jspecify.annotations.Nullable;

/**
 * What a chunk found out about the corners of cells at its edges, for the chunks next to it. The table is by position; entries do not change after they are made, so a chunk either sees all of
 * an entry or nothing. If two neighbours are made at the same time both do the work, and if an entry is lost the next one does it again: the numbers are the same.
 */
final class Edges {

    /** 64x64 corners: 16x16 chunks with cells of 4 blocks. */
    private static final int BITS = 6;

    static final class Entry {

        final int x; // in cells
        final int z;
        /** Bits per root, one height each: see Work. */
        final long[] above;
        final long[] notAbove;
        final long[] exact;
        /** The limits of the roots, lo then hi. */
        final float[] limits;
        /** Per noise the heights where it is known, and its values there, one noise after the other. */
        final long[] known;
        final float[] values;
        /** How many more chunks may ask for it. Only to throw it away early, so a wrong number does no harm. */
        int uses;

        Entry(final int x, final int z, final long[] above, final long[] notAbove, final long[] exact, final float[] limits, final long[] known, final float[] values, final int uses) {
            this.x = x;
            this.z = z;
            this.above = above;
            this.notAbove = notAbove;
            this.exact = exact;
            this.limits = limits;
            this.known = known;
            this.values = values;
            this.uses = uses;
        }
    }

    private final @Nullable Entry[] table = new Entry[1 << 2 * BITS];

    private static int place(final int x, final int z) {
        final int mask = (1 << BITS) - 1;
        return (z & mask) << BITS | x & mask;
    }

    @Nullable
    Entry get(final int x, final int z) {
        final Entry entry = this.table[place(x, z)];
        return entry != null && entry.x == x && entry.z == z ? entry : null;
    }

    void put(final Entry entry) {
        this.table[place(entry.x, entry.z)] = entry;
    }

    void remove(final int x, final int z) {
        if (this.get(x, z) != null) {
            this.table[place(x, z)] = null;
        }
    }
}
