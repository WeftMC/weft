package weft.world;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import weft.Switch;

/**
 * How often each number of a palette is in the storage of a section, and where the few are that somebody wants to know the places of. Paper counts block by block, with an
 * object for each number (since 26.1 with a list of places only for blocks that tick by chance). Here words with the same blocks as the one before
 * are counted together, and only blocks that tick by chance are looked for.
 */
public final class BlockCounts {

    public static final Switch SWITCH = Switch.of("load.counts", true);

    private final long[] words;
    private final int bits;
    private final int size;
    /** How often each number is there. */
    private final int[] counts;
    /** The numbers that are there, in the order in which they come first. Paper lists them in the same order, and with them the blocks that tick: it decides which block a random number means. */
    private final int[] order;
    private final int known;

    private BlockCounts(final long[] words, final int bits, final int size) {
        this.words = words;
        this.bits = bits;
        this.size = size;
        this.counts = new int[1 << bits];
        this.order = new int[1 << bits];
        this.known = this.count();
    }

    /** @return null if Paper has to count: another storage, or numbers that are not of a palette */
    public static BlockCounts of(final BitStorage storage) {
        return SWITCH.on() && storage.getClass() == SimpleBitStorage.class && storage.getBits() <= 8 ? new BlockCounts(storage.getRaw(), storage.getBits(), storage.getSize()) : null;
    }

    private int count() {
        final int perWord = 64 / this.bits;
        final int mask = (1 << this.bits) - 1;
        final int[] counts = this.counts;
        final int[] order = this.order;
        int known = 0;
        for (int i = 0, left = this.size; left > 0; ) {
            long word = this.words[i++];
            int same = 1;
            int here = left;
            if (left > perWord) {
                here = perWord;
                for (left -= perWord; left >= perWord && this.words[i] == word; left -= perWord) {
                    ++same;
                    ++i;
                }
            } else {
                left = 0;
            }
            for (; here > 0; --here, word >>>= this.bits) {
                final int id = (int) word & mask;
                if (counts[id] == 0) {
                    order[known++] = id;
                }
                counts[id] += same;
            }
        }
        return known;
    }

    public int known() {
        return this.known;
    }

    public int id(final int index) {
        return this.order[index];
    }

    public int count(final int id) {
        return this.counts[id];
    }

    /** Where a number is, smallest first. */
    public short[] places(final int id) {
        final short[] places = new short[this.counts[id]];
        final int perWord = 64 / this.bits;
        final int mask = (1 << this.bits) - 1;
        long low = 0L; // the lowest bit of each number of a word
        for (int i = 0; i < perWord; ++i) {
            low |= 1L << i * this.bits;
        }
        final long high = low << this.bits - 1;
        final long wanted = low * id;
        int found = 0;
        for (int i = 0, index = 0; found < places.length; ++i, index += perWord) {
            final long word = this.words[i];
            final long other = word ^ wanted;
            if ((other - low & ~other & high) == 0L) {
                continue; // nowhere in this word
            }
            long rest = word;
            for (int j = index, end = Math.min(index + perWord, this.size); j < end; ++j, rest >>>= this.bits) {
                if (((int) rest & mask) == id) {
                    places[found++] = (short) j;
                }
            }
        }
        return places;
    }
}
