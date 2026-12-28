package weft.worldgen.climate;

import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;

/** The biomes of a chunk that can be written section by section, with the same result as {@code ChunkAccess.fillBiomesFromNoise}. */
public interface WholeSections extends BiomeResolver {

    void fill(ChunkAccess chunk);

    /** One biome everywhere. */
    record One(Holder<Biome> biome) implements WholeSections {

        @Override
        public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
            return this.biome;
        }

        @Override
        public void fill(final ChunkAccess chunk) {
            final LevelHeightAccessor heights = chunk.getHeightAccessorForGeneration();
            @SuppressWarnings("unchecked")
            final Holder<Biome>[] cells = new Holder[] {this.biome};
            for (int sectionY = heights.getMinSectionY(); sectionY <= heights.getMaxSectionY(); ++sectionY) {
                chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY)).weft$fillBiomes(cells, true);
            }
        }
    }
}
