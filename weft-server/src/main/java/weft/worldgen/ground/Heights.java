package weft.worldgen.ground;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import weft.Switch;
import weft.Verify;
import weft.Weft;

/**
 * {@code Heightmap.primeHeightmaps} by layers from the top down, instead of block by block through the chunk: what a state means for the height maps is asked once per entry of a palette, and
 * sixteen columns that hold nothing are passed with one comparison.
 */
public final class Heights {

    static final Switch SWITCH = Switch.of("gen.heightmaps", true);
    private static final Heightmap.Types[] TYPES = Heightmap.Types.values();

    /** False, with nothing changed: the usual way. Else what the columns have is in the maps. A column without any such block keeps what it had. */
    public static boolean prime(final ChunkAccess chunk, final Set<Heightmap.Types> types) {
        if (!SWITCH.on() || !(chunk instanceof ProtoChunk) && chunk.getClass() != LevelChunk.class || chunk instanceof ImposterProtoChunk || types.isEmpty()) {
            return false;
        }
        final LevelChunkSection[] sections = chunk.getSections();
        for (final LevelChunkSection section : sections) {
            if (section.getStates().getClass() != PalettedContainer.class) {
                return false; // of a plugin
            }
        }
        final int minY = chunk.getMinY();
        final int[][] heights = new int[TYPES.length][];
        int all = 0;
        for (final Heightmap.Types type : types) {
            final Heightmap map = chunk.getOrCreateHeightmapUnprimed(type);
            final int[] old = heights[type.ordinal()] = new int[256];
            for (int column = 0; column < 256; ++column) {
                old[column] = map.getFirstAvailable(column & 15, column >> 4) - minY;
            }
            all |= 1 << type.ordinal();
        }
        final byte[] open = new byte[256]; // the maps that have not found their block in this column
        java.util.Arrays.fill(open, (byte)all);
        int left = 256;
        for (int i = sections.length - 1; i >= 0 && left > 0; --i) {
            if (!sections[i].hasOnlyAir()) {
                left -= section(((PalettedContainer<BlockState>)sections[i].getStates()).data, i << 4, all, open, heights);
            }
        }
        if (Weft.VERIFY) {
            check(chunk, types, heights);
        }
        for (final Heightmap.Types type : types) {
            chunk.getOrCreateHeightmapUnprimed(type).weft$set(heights[type.ordinal()]);
        }
        return true;
    }

    /** How many columns are done with all of their maps in here. */
    private static int section(final PalettedContainer.Data<BlockState> data, final int bottom, final int all, final byte[] open, final int[][] heights) {
        final Palette<BlockState> palette = data.palette();
        final BitStorage storage = data.storage();
        final int bits = storage.getBits();
        // what the entries mean. The palette of all states is too long for that
        final int entries = palette.getSize();
        final byte[] kinds = bits <= 8 && entries <= 256 ? new byte[Math.max(entries, 1 << bits)] : null;
        if (kinds != null) {
            int any = 0;
            for (int id = 0; id < entries; ++id) {
                any |= kinds[id] = (byte)kind(palette.valueFor(id), all);
            }
            if (any == 0) {
                return 0;
            }
        }
        final long[] raw = storage.getRaw();
        int done = 0;
        int lastId = -1;
        int lastKind = 0;
        long empty = 0L;
        boolean known = false; // sixteen blocks that look like this are nothing for any map
        for (int y = 15; y >= 0; --y) {
            for (int z = 0; z < 16; ++z) {
                final long word = bits == 4 ? raw[y << 4 | z] : 0L;
                if (bits == 4 && known && word == empty) {
                    continue;
                }
                int seen = 0;
                for (int x = 0; x < 16; ++x) {
                    final int id = bits == 4 ? (int)(word >>> (x << 2)) & 15 : storage.get(y << 8 | z << 4 | x);
                    if (kinds == null && id != lastId) {
                        lastId = id;
                        lastKind = kind(palette.valueFor(id), all);
                    }
                    final int kind = kinds != null ? kinds[id] : lastKind;
                    seen |= kind;
                    final int column = z << 4 | x;
                    int found = kind & open[column];
                    if (found != 0) {
                        open[column] ^= (byte)found;
                        done += open[column] == 0 ? 1 : 0;
                        for (; found != 0; found &= found - 1) {
                            heights[Integer.numberOfTrailingZeros(found)][column] = bottom + y + 1;
                        }
                    }
                }
                if (seen == 0) {
                    known = true;
                    empty = word;
                }
            }
        }
        return done;
    }

    /** A bit per map for which the state counts. */
    private static int kind(final BlockState state, final int all) {
        if (state.is(Blocks.AIR)) {
            return 0;
        }
        int kind = 0;
        for (int bits = all; bits != 0; bits &= bits - 1) {
            final int type = Integer.numberOfTrailingZeros(bits);
            final Predicate<BlockState> counts = TYPES[type].isOpaque();
            kind |= counts.test(state) ? 1 << type : 0;
        }
        return kind;
    }

    /** Block by block, as in the game. */
    private static void check(final ChunkAccess chunk, final Set<Heightmap.Types> types, final int[][] heights) {
        for (final Heightmap.Types type : types) {
            boolean same = true;
            for (int column = 0; column < 256; ++column) {
                final int x = column & 15;
                final int z = column >> 4;
                int right = chunk.getOrCreateHeightmapUnprimed(type).getFirstAvailable(x, z);
                for (int y = chunk.getMaxY(); y >= chunk.getMinY(); --y) {
                    final BlockState state = chunk.getBlockState(new net.minecraft.core.BlockPos(chunk.getPos().getBlockX(x), y, chunk.getPos().getBlockZ(z)));
                    if (!state.is(Blocks.AIR) && type.isOpaque().test(state)) {
                        right = y + 1;
                        break;
                    }
                }
                same &= right - chunk.getMinY() == heights[type.ordinal()][column];
            }
            Verify.check("gen.heightmaps", same, () -> type + " of chunk " + chunk.getPos());
        }
    }

    private Heights() {
    }
}
