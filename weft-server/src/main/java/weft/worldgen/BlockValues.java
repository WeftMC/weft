package weft.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/** The values that a density function has at the blocks of one chunk, as {@code sampleVolume} over the chunk gives them (a single question may be rounded in another way). */
public interface BlockValues {

    /** False only if the value is 0 or less at every block of this part of a column, both heights included. True may be wrong, that only costs time. x and z from 0 to 15, y in the world. */
    boolean some(int x, int z, int fromY, int toY);

    float at(int x, int y, int z);

    /** Block by block from the volume of a chunk, as {@code MaterialRuleContext.getDensitiesInChunk}: a function that does not look at the height is asked at the height 0. */
    static BlockValues ofPaper(final DensitySampler.Bound sampler, final DensityFunction function, final DensityVolume blocks) {
        final boolean flat = (function.domainAxes() & DensityFunction.AXIS_Y) == 0;
        final DensityVolume volume = flat ? new DensityVolume(blocks.sizeX(), 1, blocks.sizeZ(), blocks.minBlockX(), 0, blocks.minBlockZ()) : blocks;
        final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
        sampler.sampleVolume(buffer, volume);
        return new BlockValues() {
            @Override
            public boolean some(final int x, final int z, final int fromY, final int toY) {
                return true;
            }

            @Override
            public float at(final int x, final int y, final int z) {
                return buffer.get(volume.indexUnchecked(x, flat ? 0 : y - volume.minBlockY(), z));
            }
        };
    }
}
