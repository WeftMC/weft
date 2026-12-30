package weft.worldgen;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import weft.Switch;

/**
 * The blocks of a vein of ore. Which columns of blocks the spheres of a vein cover is the way of the game; what is saved is per block: the place in the world, the search for its section,
 * the tests of the ore for a block that the one before was too, and the counting for a block that counts like the one before. The order is that of the original, because the decision to
 * leave out an ore beside air draws a random number.
 *
 * <p>One object per vein, on one thread.</p>
 */
public final class Ores {

    public static final Switch SWITCH = Switch.of("gen.ores", true);

    private final WorldGenRegion region;
    private final RandomSource random;
    private final float discard;
    private final BlockReplacement[] targets;
    private final int lowest;
    private final int highest;
    // the section the last block was in
    private LevelChunkSection section;
    private PalettedContainer<BlockState> states;
    private int sectionX;
    private int sectionY;
    private int sectionZ;
    private boolean finished; // the chunk is loaded for the players already: the server thread can change it or lend it to the thread that saves it at any moment
    // what the ore thinks of the block it looked at last
    private int lastId = -1;
    private BlockState last;
    private int match = -1; // the first target that takes this block
    private int target = -1; // the one whose id in the palette is known, for the last block
    private int targetId;
    private boolean placed;

    private Ores(final WorldGenRegion region, final RandomSource random, final OreFeature ore) {
        this.region = region;
        this.random = random;
        this.discard = ore.discardChanceOnAirExposure();
        this.targets = ore.targetStates().toArray(new BlockReplacement[0]);
        this.lowest = region.getMinY();
        this.highest = region.getMaxY();
    }

    /** Whether the tests of the ore only look at the block and draw no random numbers. */
    public static boolean known(final OreFeature ore) {
        final List<BlockReplacement> targets = ore.targetStates();
        if (ore.getClass() != OreFeature.class) { // another class can have a checkAirExposure of its own
            return false;
        }
        for (int i = 0; i < targets.size(); ++i) {
            final Class<?> test = targets.get(i).target().getClass();
            if (test != TagMatchTest.class && test != BlockMatchTest.class && test != BlockStateMatchTest.class) {
                return false;
            }
        }
        return true;
    }

    /** The spheres are x, y, z, radius; a negative radius is none. */
    public static boolean fill(
        final WorldGenRegion region, final RandomSource random, final OreFeature ore, final double[] spheres, final int x, final int z, final int width
    ) {
        final Ores ores = new Ores(region, random, ore);
        ores.fill(spheres, x, z, width);
        return ores.placed;
    }

    private void fill(final double[] spheres, final int x, final int z, final int width) {
        final int[] low = new int[width * width];
        final int[] high = new int[width * width];
        Arrays.fill(low, Integer.MAX_VALUE);
        Arrays.fill(high, Integer.MIN_VALUE);
        final double[] far = new double[width];
        int from = width; // the columns along x with a block in them
        int to = -1;
        for (int sphere = 0; sphere < spheres.length; sphere += 4) {
            final double radius = spheres[sphere + 3];
            if (radius < 0.0) {
                continue;
            }
            final double square = radius * radius;
            final double centreX = spheres[sphere];
            final double middle = spheres[sphere + 1] - 0.5;
            final double centreZ = spheres[sphere + 2];
            final int minX = Math.max(Mth.floor(centreX - radius), x);
            final int minZ = Math.max(Mth.floor(centreZ - radius), z);
            final int maxX = Math.clamp(Mth.floor(centreX + radius), minX, x + width - 1);
            final int maxZ = Math.clamp(Mth.floor(centreZ + radius), minZ, z + width - 1);
            for (int bz = minZ; bz <= maxZ; ++bz) {
                final double d = bz + 0.5 - centreZ;
                far[bz - z] = d * d;
            }
            from = Math.min(from, minX - x);
            to = Math.max(to, maxX - x);
            for (int bx = minX; bx <= maxX; ++bx) {
                final double dx = bx + 0.5 - centreX;
                final double left = square - dx * dx;
                if (left <= 0.0) {
                    continue;
                }
                for (int bz = minZ - z, column = (bx - x) * width + bz; bz <= maxZ - z; ++bz, ++column) {
                    final double rest = left - far[bz];
                    if (rest <= 0.0) {
                        continue;
                    }
                    final double half = Math.sqrt(rest);
                    final int bottom = Math.max(Mth.floor(middle - half) + 1, this.lowest);
                    final int top = Math.min(Mth.ceil(middle + half) - 1, this.highest);
                    if (bottom <= top) {
                        low[column] = Math.min(low[column], bottom);
                        high[column] = Math.max(high[column], top);
                    }
                }
            }
        }
        for (int bx = from; bx <= to; ++bx) {
            for (int bz = 0; bz < width; ++bz) {
                final int bottom = low[bx * width + bz];
                if (bottom != Integer.MAX_VALUE) {
                    this.column(x + bx, z + bz, bottom, high[bx * width + bz]);
                }
            }
        }
    }

    /** All blocks of a column from the lowest to the highest in a sphere, also those between two spheres. */
    private void column(final int x, final int z, final int bottom, final int top) {
        for (int y = bottom; y <= top; ++y) {
            if (this.section == null || this.sectionY != y >> 4 || this.sectionX != x >> 4 || this.sectionZ != z >> 4) {
                if (!this.enter(x, y, z)) {
                    continue;
                }
            }
            this.block(x, y, z);
        }
    }

    /** False if the vein may not change the block. */
    private boolean enter(final int x, final int y, final int z) {
        this.section = null;
        if (!this.region.weft$canWrite(x >> 4, z >> 4) && !this.region.ensureCanWrite(new BlockPos(x, y, z))) {
            return false; // the next block asks again
        }
        final ChunkAccess chunk = this.region.getChunk(x >> 4, z >> 4);
        final LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
        this.states = section.getStates();
        this.finished = chunk instanceof ImposterProtoChunk;
        this.sectionX = x >> 4;
        this.sectionY = y >> 4;
        this.sectionZ = z >> 4;
        this.lastId = -1;
        if (this.region.weft$canWrite(x >> 4, z >> 4)) {
            this.section = section; // else every block has to be asked for
            return true;
        }
        this.section = section;
        this.block(x, y, z);
        this.section = null;
        return false;
    }

    private void block(final int x, final int y, final int z) {
        final int index = (y & 15) << 8 | (z & 15) << 4 | x & 15;
        final int id = this.states.data.storage().get(index);
        if (id != this.lastId) {
            this.lastId = id;
            this.target = -1;
            final BlockState state = this.states.data.palette().valueFor(id);
            if (state != this.last) {
                this.last = state;
                this.match = -1;
                for (int i = 0; i < this.targets.length; ++i) {
                    if (this.targets[i].target().test(state, BlockPos.ZERO, this.random)) { // does not look at the place and draws nothing, see known
                        this.match = i;
                        break; // the game does not try another one either, even if the block lies beside air
                    }
                }
            }
        }
        if (this.match >= 0 && (this.discard <= 0.0F || !(this.discard >= 1.0F) && this.random.nextFloat() >= this.discard || !this.besideAir(x, y, z))) {
            this.place(this.match, index);
        }
    }

    private void place(final int target, final int index) {
        this.placed = true;
        final BlockState state = this.targets[target].state();
        if (this.finished) {
            putFinished(this.section, index, state);
            this.lastId = -1;
            return;
        }
        if (this.target != target) {
            if (!this.section.weft$countsAlike(this.last, state)) {
                this.section.setBlockState(index & 15, index >> 8, index >> 4 & 15, state, false);
                this.lastId = -1; // there may be a new palette now
                return;
            }
            final PalettedContainer.Data<BlockState> before = this.states.data;
            this.targetId = this.states.weft$idFor(state); // may put another storage and palette in place
            if (this.states.data != before) {
                this.lastId = this.states.data.storage().get(index);
            }
            this.target = target;
        }
        this.states.weft$setId(index, this.targetId, state);
    }

    /** Ore in land that was there before: block by block with the lock, so each asks again whether the section is lent, and before its palette gets a new entry. */
    static void putFinished(final LevelChunkSection section, final int index, final BlockState state) {
        section.setBlockState(index & 15, index >> 8, index >> 4 & 15, state, true);
    }

    private boolean besideAir(final int x, final int y, final int z) {
        for (final Direction direction : DIRECTIONS) {
            if (this.isAir(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ())) {
                return true;
            }
        }
        return false;
    }

    private static final Direction[] DIRECTIONS = Direction.values();

    private boolean isAir(final int x, final int y, final int z) {
        if (y < this.lowest || y > this.highest) {
            return true;
        }
        LevelChunkSection section = this.section;
        if (x >> 4 != this.sectionX || y >> 4 != this.sectionY || z >> 4 != this.sectionZ) {
            final ChunkAccess chunk = this.region.getChunk(x >> 4, z >> 4);
            section = chunk.getSection(chunk.getSectionIndex(y));
        }
        return section.getBlockState(x & 15, y & 15, z & 15).isAir();
    }
}
