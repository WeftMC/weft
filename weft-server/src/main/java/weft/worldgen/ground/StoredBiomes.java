package weft.worldgen.ground;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/** The biomes that the blocks of a chunk have, as {@code ChunkAccess.getBiome} says. Most sections have only one, then nothing is read. For one thread, while nobody changes them. */
final class StoredBiomes {

    private final int minY;
    private final int maxY;
    private final PalettedContainerRO<Holder<Biome>>[] sections;
    /** Per section its only biome, or null. */
    private final @Nullable Holder<Biome>[] only;

    @SuppressWarnings("unchecked")
    StoredBiomes(final ChunkAccess chunk) {
        final LevelChunkSection[] sections = chunk.getSections();
        this.minY = chunk.getMinY();
        this.maxY = this.minY + sections.length * 16 - 1;
        this.sections = new PalettedContainerRO[sections.length];
        this.only = new Holder[sections.length];
        for (int i = 0; i < sections.length; ++i) {
            this.sections[i] = sections[i].getBiomes();
            this.only[i] = this.sections[i] instanceof final PalettedContainer<Holder<Biome>> container && container.data.palette().getSize() == 1 ? container.data.palette().valueFor(0) : null;
        }
    }

    /** x and z in the chunk or in the world, y in the world: above and below the chunk it is that of the last block. */
    Holder<Biome> at(final int x, final int y, final int z) {
        final int up = Math.clamp(y, this.minY, this.maxY) - this.minY;
        final Holder<Biome> only = this.only[up >> 4];
        return only != null ? only : this.sections[up >> 4].get(x & 15, up & 15, z & 15);
    }

    /** The lowest height, not below lowest, down to which the column has the biome that it has at y. */
    int sameDownTo(final int x, final int y, final int z, final Holder<Biome> biome, final int lowest) {
        int at = y;
        while (at > lowest) {
            final int up = Math.clamp(at - 1, this.minY, this.maxY) - this.minY;
            final Holder<Biome> only = this.only[up >> 4];
            if (only != null) {
                if (only != biome) {
                    return at;
                }
                at = up < 16 ? lowest : Math.max(lowest, (up & ~15) + this.minY);
            } else if (this.sections[up >> 4].get(x & 15, up & 15, z & 15) == biome) {
                --at;
            } else {
                return at;
            }
        }
        return at;
    }
}
