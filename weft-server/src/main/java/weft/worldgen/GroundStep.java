package weft.worldgen;

import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jspecify.annotations.Nullable;

/**
 * Another way to do what {@code NoiseBasedChunkGenerator.generateCarvingMask} and {@code ChunkTerrainBuilder} do in one world, with the same result: the solid ground of the noise becomes
 * blocks. Works on {@link Cells} and asks {@link Terrain#noise()}. One object per world serves all generation threads at the same time.
 */
public interface GroundStep {

    /** False if this chunk has to go Paper's way. */
    boolean knows(Terrain terrain, @Nullable ServerLevel level, Terrain.Wish wish);

    /**
     * Turns the solid ground in the cells into blocks, only after {@link #knows}. {@code generator.weft$carvers} says which carvers start in a chunk.
     *
     * @param noiseBiomes for the carvers: not the biomes that are stored in the chunks
     */
    void build(Terrain terrain, Cells cells, NoiseBasedChunkGenerator generator, @Nullable ServerLevel level, @Nullable WorldGenRegion region, NoiseBiomeResolver noiseBiomes,
        Set<Holder<Biome>> possibleBiomes, Terrain.Wish wish);

    /** What the carvers take away, for Paper's code. Null: nothing. */
    @Nullable
    CarvingMask mask(Terrain terrain, NoiseBasedChunkGenerator generator, @Nullable WorldGenRegion region, NoiseBiomeResolver noiseBiomes);
}
