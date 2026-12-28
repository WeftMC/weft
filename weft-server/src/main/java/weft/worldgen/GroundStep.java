package weft.worldgen;

import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jspecify.annotations.Nullable;

/**
 * Another way to do what {@code MaterialSystem.buildSurface} and {@code NoiseBasedChunkGenerator.generateCarvers} do in one world, with the same result. Works on {@link Terrain#cells()},
 * asks {@link Terrain#noise()}, and changes blocks in Paper's order, see {@link Cells}. One object per world serves all generation threads at the same time.
 */
public interface GroundStep {

    /** False, with nothing changed, if this chunk has to go Paper's way. */
    boolean surface(Terrain terrain, WorldGenerationContext context, BiomeManager biomes, Set<Holder<Biome>> possibleBiomes);

    /**
     * The same for the carvers. {@code generator.weft$carvers} says which ones start in a chunk.
     *
     * @param uncached the biomes that the carvers and the top material ask for, which are not those that are stored in the chunks
     */
    boolean carve(Terrain terrain, WorldGenerationContext context, NoiseBasedChunkGenerator generator, @Nullable WorldGenRegion region, BiomeResolver uncached, BiomeManager biomes);
}
