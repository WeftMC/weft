package weft.worldgen.climate;

import java.util.Arrays;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/** The biomes of the cells of a chunk that can be written section by section, with the same result as {@code NoiseBiomeChunk.fillSections}. */
public interface WholeSections extends NoiseBiomeResolver {

    /** The sections from the number from up to before the number to. The section 0 begins at minQuartY. */
    void fill(PalettedContainerFactory factory, PalettedContainerRO<Holder<Biome>>[] sections, int from, int to, int minQuartY);

    /** The biomes of all cells, at y * 16 + z * 4 + x. If all are one, nothing else is needed; the others come into the palette in the order of the game. */
    static PalettedContainer<Holder<Biome>> section(final PalettedContainerFactory factory, final Holder<Biome>[] cells, final boolean one) {
        final Holder<Biome> first = cells[0];
        final PalettedContainer<Holder<Biome>> filled = new PalettedContainer<>(first, factory.noiseBiomeStrategy(), null);
        for (int i = one ? 64 : 1; i < 64; ++i) {
            final int cell = (i >> 2 & 3) << 4 | (i & 3) << 2 | i >> 4; // x, then y, then z
            if (cells[cell] != first) {
                filled.set(cell, cells[cell]);
            }
        }
        return filled;
    }

    /** One biome everywhere. */
    record One(Holder<Biome> biome) implements WholeSections {

        @Override
        public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
            return this.biome;
        }

        @Override
        public void fill(final PalettedContainerFactory factory, final PalettedContainerRO<Holder<Biome>>[] sections, final int from, final int to, final int minQuartY) {
            @SuppressWarnings("unchecked")
            final Holder<Biome>[] cells = new Holder[] {this.biome};
            Arrays.fill(sections, from, to, section(factory, cells, true)); // nobody writes into them
        }
    }
}
