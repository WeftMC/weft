package weft.worldgen;

import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;

/**
 * Another way to compute what {@code NoiseBasedChunkGenerator.doFill} and its questions about places without a chunk compute for one world, with the same result to the last bit.
 * One object per world ({@link Steps}) serves all generation threads at the same time: what it writes to while it works is per thread, and it keeps no chunk.
 */
public interface NoiseStep {

    /**
     * Fills {@link Terrain#cells()}, which are all air: blocks, both heights, {@link Cells#changed}, {@link Cells#ticks} and the marks for fluids in the chunk, those two in the
     * order of doFill (z, then x, then y downwards). Null, with nothing written, if this chunk has to go Paper's way.
     */
    @Nullable
    InChunk fill(Terrain terrain);

    /** The answers for the steps after this one if a plugin or Paper's way made the blocks. Null: Paper's answers. */
    @Nullable
    InChunk inChunk(Terrain terrain);

    int UNKNOWN = Integer.MAX_VALUE;
    int NONE = Integer.MIN_VALUE;

    /**
     * What {@code getBaseHeight} finds, no structures and no old chunks: the height above the highest block that passes, or {@link #NONE}. {@link #UNKNOWN} if Paper has to do it.
     */
    default int baseHeight(final int x, final int z, final Predicate<BlockState> stop) {
        return UNKNOWN;
    }

    /** The blocks of {@code getBaseColumn}, from the lowest height of the noise. False if Paper has to do it. */
    default boolean baseColumn(final int x, final int z, final BlockState[] column) {
        return false;
    }

    /**
     * The climate of a column of cells of 4x4x4 blocks: temperature, humidity, continentalness, erosion and weirdness into the first five places of out, then the depth of count cells
     * from minQuartY upwards. Only if the samplers of the router have the same bits however they are asked, with or without caches, one by one or for a volume. False: ask them.
     */
    default boolean climate(final int quartX, final int quartZ, final int minQuartY, final int count, final float[] out) {
        return false;
    }

    /** What the surface and the carvers ask the noise of a chunk. One thread at a time. x and z from 0 to 15. */
    interface InChunk {

        /** {@code Mth.floor} of the router's chunkSurfaceLevel at this column, from the volume of the chunk. */
        int surfaceLevel(int x, int z);

        /** Positions in the world, as in Paper. */
        Aquifer aquifer();

        /** For the densities of ore veins. */
        BlockValues values(DensityFunction function);

        /** After the carvers: nobody asks any more. */
        default void done() {
        }
    }
}
