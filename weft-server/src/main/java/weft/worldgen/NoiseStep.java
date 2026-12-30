package weft.worldgen;

import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;

/**
 * Another way to compute what a {@code NoiseChunk} computes for the chunks of one world and for questions about places without a chunk, with the same result to the last bit.
 * One object per world ({@link Steps}) serves all generation threads at the same time: what it writes to while it works is per thread, and it keeps no chunk.
 */
public interface NoiseStep {

    /**
     * Fills the cells, which are all air: {@link States#SOLID}, fluids and air, {@link Cells#surface}, {@link Cells#changed} and {@link Cells#update}. Null, with nothing written, if this
     * chunk has to go Paper's way.
     */
    @Nullable
    InChunk fill(Terrain terrain, Cells cells);

    int UNKNOWN = Integer.MAX_VALUE;
    int NONE = Integer.MIN_VALUE;

    /**
     * What {@code getFirstFreeHeight} finds, no structures and no old chunks: the height above the highest block, or above the highest solid one, or {@link #NONE}. {@link #UNKNOWN} if Paper
     * has to do it.
     */
    default int baseHeight(final int x, final int z, final boolean solid) {
        return UNKNOWN;
    }

    /** The blocks of {@code getBaseColumn}, into an empty column over all heights of the noise. False if Paper has to do it. */
    default boolean baseColumn(final int x, final int z, final NoiseColumn column) {
        return false;
    }

    /**
     * The climate of a column of cells of 4x4x4 blocks: temperature, humidity, continentalness, erosion and weirdness into the first five places of out, then the depth of count cells
     * from minQuartY upwards. Only if the samplers of the router have the same bits however they are asked, with or without caches, one by one or for a volume. False: ask them.
     */
    default boolean climate(final int quartX, final int quartZ, final int minQuartY, final int count, final float[] out) {
        return false;
    }

    /** What the ground asks the noise of a chunk. One thread at a time. x and z from 0 to 15. */
    interface InChunk {

        /** {@code Mth.floor} of the router's chunkSurfaceLevel at this column, from the volume of the chunk. */
        int surfaceLevel(int x, int z);

        /** Positions in the world, as in Paper. */
        Aquifer aquifer();

        /** The highest height with a block, counted from the lowest height of the noise, or -1: {@code NoiseChunk.volumeWithBlocks} ends there. */
        int highest();

        /** For the densities of ore veins: as {@code MaterialRuleContext} has them after it was told to fill them, so only for heights up to {@link #highest}. */
        BlockValues values(DensityFunction function);

        /** Whether the aquifer says that a fluid flows after it was asked for the highest block of this column (or the lowest place if there is none). The cells are still those of the noise. */
        boolean flows(Cells cells, int x, int z);

        /** Nobody asks any more. */
        default void done() {
        }
    }
}
