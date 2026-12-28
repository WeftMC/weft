package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@link BlockBiomes} against {@code BiomeManager.getBiome}. */
class BlockBiomesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theSameBiomes() {
        final Random random = new Random(4L + Long.getLong("weft.test.seed", 0L));
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] all = new Holder[4];
        for (int i = 0; i < 4; ++i) {
            all[i] = Holder.direct(null);
        }
        long down = 0L;
        for (int n = 0; n < 200; ++n) {
            final long salt = random.nextLong();
            final int patch = new int[] {1, 2, 5, 40}[random.nextInt(4)]; // size of the areas of one biome
            final BiomeManager manager = new BiomeManager((x, y, z) -> all[new Random(salt ^ Math.floorDiv(x, patch) * 341873128712L ^ Math.floorDiv(y, patch) * 42317861L ^ Math.floorDiv(z, patch) * 132897987541L).nextInt(4)], random.nextLong());
            final int chunkX = random.nextInt(3) == 0 ? 1_874_999 : random.nextInt(4000) - 2000;
            final int chunkZ = random.nextInt(3) == 0 ? -1_875_000 : random.nextInt(4000) - 2000;
            final int height = new int[] {0, -64, 2031, -2032}[random.nextInt(4)];
            final BlockBiomes biomes = BlockBiomes.of(manager, chunkX, chunkZ);
            for (int i = 0; i < 2000; ++i) {
                final int x = (chunkX << 4) + random.nextInt(16);
                final int y = height + random.nextInt(60) - 30;
                final int z = (chunkZ << 4) + random.nextInt(16);
                final Holder<Biome> right = manager.getBiome(x, y, z);
                assertSame(right, biomes.at(x, y, z));
                final int lowest = y - random.nextInt(40);
                final int to = biomes.sameDownTo(x, y, z, lowest);
                assertTrue(to >= lowest && to <= y);
                for (int below = to; below <= y; ++below) {
                    assertSame(right, manager.getBiome(x, below, z));
                }
                down += y - to;
            }
        }
        assertTrue(down > 100_000L || !BlockBiomes.SWITCH.enabled(), "down " + down);
    }
}
