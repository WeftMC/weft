package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMapper;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** {@link BlockBiomes} against {@code CachedChunkBiomeResolver}: the biome of each block, and what is in the palettes. */
class BlockBiomesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theSameBiomes() {
        final Random random = new Random(4L + Long.getLong("weft.test.seed", 0L));
        final IdMapper<Holder<Biome>> numbers = new IdMapper<>();
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] all = new Holder[20];
        for (int i = 0; i < all.length; ++i) {
            numbers.add(all[i] = Holder.Reference.createStandAlone(null, ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace("test" + i)))); // each only equal to itself
        }
        final Strategy<Holder<Biome>> strategy = Strategy.createForBiomes(numbers);
        int one = 0;
        int several = 0;
        for (int n = 0; n < 600; ++n) {
            final long salt = random.nextLong();
            final int patch = new int[] {1, 2, 5, 40}[random.nextInt(4)]; // size of the areas of one biome
            final int kinds = new int[] {2, 4, 20}[random.nextInt(3)];
            final int sections = 1 + random.nextInt(6);
            final int minSection = new int[] {-4, 0, -127, 127 - sections}[random.nextInt(4)];
            final int chunkX = random.nextInt(3) == 0 ? 1_874_998 : random.nextInt(4000) - 2000;
            final int chunkZ = random.nextInt(3) == 0 ? -1_874_999 : random.nextInt(4000) - 2000;
            final NoiseBiomeResolver biomes = (x, y, z) ->
                all[new Random(salt ^ Math.floorDiv(x, patch) * 341873128712L ^ Math.floorDiv(y, patch) * 42317861L ^ Math.floorDiv(z, patch) * 132897987541L).nextInt(kinds)];
            final ChunkAccess chunk = Mockito.mock(ChunkAccess.class);
            Mockito.when(chunk.getPos()).thenReturn(new ChunkPos(chunkX, chunkZ));
            Mockito.when(chunk.getMinSectionY()).thenReturn(minSection);
            Mockito.when(chunk.getSectionsCount()).thenReturn(sections);
            final long seed = random.nextLong();
            final BiomeResolver paper = new CachedChunkBiomeResolver(chunk, biomes, seed);
            final BiomeResolver ours = BlockBiomes.of(chunk, new BlockBiomes.Around(StaticCache2D.create(chunkX, chunkZ, 1, (x, z) -> biomes)), seed);
            for (int i = 0; i < sections; ++i) {
                final PalettedContainer<Holder<Biome>> before = new PalettedContainer<>(all[random.nextInt(all.length)], strategy, null);
                final int minY = minSection + i << 4;
                final PalettedContainer<Holder<Biome>> right = paper.fillSection(before, chunkX << 4, minY, chunkZ << 4);
                final PalettedContainer<Holder<Biome>> found = ours.fillSection(before, chunkX << 4, minY, chunkZ << 4);
                assertEquals(right.data.storage().getBits(), found.data.storage().getBits());
                assertEquals(right.data.palette().getSize(), found.data.palette().getSize());
                for (int k = 0; right.data.storage().getBits() < 4 && k < right.data.palette().getSize(); ++k) {
                    assertSame(right.data.palette().valueFor(k), found.data.palette().valueFor(k));
                }
                for (int at = 0; at < 4096; ++at) {
                    assertSame(right.get(at & 15, at >> 8, at >> 4 & 15), found.get(at & 15, at >> 8, at >> 4 & 15));
                }
                if (right.data.palette().getSize() == 1) {
                    ++one;
                } else {
                    ++several;
                }
                for (int k = 0; k < 20; ++k) {
                    final int x = (chunkX << 4) + random.nextInt(16);
                    final int y = minY + random.nextInt(16);
                    final int z = (chunkZ << 4) + random.nextInt(16);
                    assertSame(right.get(x & 15, y & 15, z & 15), ours.getBiome(x, y, z));
                }
            }
        }
        assertTrue(one > 50 && several > 500, one + " " + several);
        System.out.println(one + " sections with one biome, " + several + " with several");
    }
}
