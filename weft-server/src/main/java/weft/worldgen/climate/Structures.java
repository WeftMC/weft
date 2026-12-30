package weft.worldgen.climate;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.WeftFlat;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/** What each chunk asks about structures, without looking at every place. */
public final class Structures {

    public static final Switch SWITCH = Switch.of("gen.structures", true);

    private Structures() {
    }

    /**
     * For structures that look for their height first and are only then refused because of the biome there. A quarter of the chunks of the Nether tries a fossil, which costs a whole column of
     * blocks each time, and few of them are in a soul sand valley.
     *
     * @return true if the biome is a wrong one at every height; false says nothing
     */
    public static boolean wrongBiome(final Structure.GenerationContext context, final int blockX, final int blockY, final int blockZ) {
        if (!SWITCH.on() || context.chunkGenerator().getClass() != NoiseBasedChunkGenerator.class
            || !(context.biomeSource() instanceof final MultiNoiseBiomeSource source) || source.getClass() != MultiNoiseBiomeSource.class) {
            return false;
        }
        final Climate.Sampler sampler = context.randomState().sampler();
        if (!isFlat(sampler)) {
            return false;
        }
        // the question will be asked again, and of equally near biomes the last one found wins
        return !source.weft$withoutMemory(() -> context.validBiome().test(source.getNoiseBiome(blockX >> 2, blockY >> 2, blockZ >> 2, sampler)));
    }

    /** Whether all of the climate, the depth too, is the same at all heights: then so are the biomes of a column. */
    private static boolean isFlat(final Climate.Sampler sampler) {
        return WeftFlat.of(sampler.depth(), 0, 0) && WeftFlat.of(sampler.temperature(), 0, 0) && WeftFlat.of(sampler.humidity(), 0, 0) && WeftFlat.of(sampler.continentalness(), 0, 0)
            && WeftFlat.of(sampler.erosion(), 0, 0) && WeftFlat.of(sampler.weirdness(), 0, 0);
    }

    public static LongSet packed(final List<ChunkPos> positions) {
        final LongOpenHashSet set = new LongOpenHashSet(positions.size());
        for (final ChunkPos position : positions) {
            set.add(position.pack());
        }
        return set;
    }

    /**
     * {@code hasStructureChunkInRange}: a spread placement has one place per square of its grid, so only these are asked.
     *
     * @return 1 yes, 0 no, -1 not known here
     */
    public static int inRange(final ChunkGeneratorStructureState state, final Holder<StructureSet> set, final int chunkX, final int chunkZ, final int range) {
        final StructurePlacement placement = set.value().placement();
        final boolean keyed = placement.getClass() == ChunkGeneratorStructureState.KeyedRandomSpreadStructurePlacement.class;
        if (!SWITCH.on() || !keyed && placement.getClass() != RandomSpreadStructurePlacement.class || range < 0 || range > 64 || Math.abs((long)chunkX) > 1 << 28 || Math.abs((long)chunkZ) > 1 << 28) {
            return -1;
        }
        final RandomSpreadStructurePlacement spread = (RandomSpreadStructurePlacement)placement;
        final net.minecraft.resources.@Nullable ResourceKey<StructureSet> key = keyed ? ((ChunkGeneratorStructureState.KeyedRandomSpreadStructurePlacement)placement).key : null;
        final int spacing = spread.spacing();
        for (int x = Math.floorDiv(chunkX - range, spacing), endX = Math.floorDiv(chunkX + range, spacing); x <= endX; ++x) {
            for (int z = Math.floorDiv(chunkZ - range, spacing), endZ = Math.floorDiv(chunkZ + range, spacing); z <= endZ; ++z) {
                final ChunkPos place = spread.getPotentialStructureChunk(state.getLevelSeed(), x * spacing, z * spacing);
                if (Math.abs(place.x() - chunkX) <= range && Math.abs(place.z() - chunkZ) <= range && placement.isStructureChunk(state, place.x(), place.z(), key)) {
                    return 1;
                }
            }
        }
        return 0;
    }
}
