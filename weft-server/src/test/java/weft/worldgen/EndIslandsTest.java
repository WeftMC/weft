package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.EndIslandFunction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.EndIslands;

/** {@link EndIslands} against the function of the game. */
class EndIslandsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static DensitySampler sampler(final long seed) {
        return new EndIslandFunction().compileSampler(new net.minecraft.world.level.levelgen.densityfunction.DensityFunction.CompileContext() {
            @Override
            public net.minecraft.world.level.levelgen.synth.Noise createNoiseSampler(final net.minecraft.core.Holder<net.minecraft.world.level.levelgen.synth.NormalNoise> noise) {
                throw new UnsupportedOperationException();
            }

            @Override
            public net.minecraft.util.RandomSource createRandom(final net.minecraft.resources.Identifier name) {
                throw new UnsupportedOperationException();
            }

            @Override
            public net.minecraft.util.RandomSource createEndIslandRandom() {
                return new net.minecraft.world.level.levelgen.LegacyRandomSource(seed);
            }

            @Override
            public net.minecraft.world.level.levelgen.densityfunction.op.upscale.Upscaler.Cache upscalerCache() {
                throw new UnsupportedOperationException();
            }

            @Override
            public net.minecraft.world.level.levelgen.VerticalAnchor.Context verticalAnchors() {
                throw new UnsupportedOperationException();
            }
        });
    }

    @Test
    void theSameIslands() {
        final Random random = new Random(9L + Long.getLong("weft.test.seed", 0L));
        final int[] edges = {0, -1, 7, 8, -8, 16 * 64, -16 * 64, 16 * 65, 29_999_999, -30_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE, 3_000_000};
        int islands = 0;
        for (int n = 0; n < 4; ++n) {
            final DensitySampler sampler = sampler(random.nextLong());
            final DensitySampler paper = sampler instanceof final EndIslands own ? own.paper() : sampler;
            for (int t = 0; t < 20_000; ++t) {
                final int range = t % 3 == 0 ? 3000 : t % 3 == 1 ? 60_000 : 30_000_000;
                final int x = t % 10 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(2 * range) - range;
                final int z = t % 11 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(2 * range) - range;
                final float right = paper.sampleValue(SamplerContext.EMPTY_UNCACHED, x, 0, z);
                assertEquals(right, sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, x, 5, z), "at " + x + " " + z);
                islands += right > -0.84375F ? 1 : 0;
            }
            final DensityVolume volume = new DensityVolume(3, 5, 3, 5000 * n - 9000, -8, 3300, 8, 4, 8);
            final DensityBuffer a = DensityBuffer.createUnpooled(volume.size());
            final DensityBuffer b = DensityBuffer.createUnpooled(volume.size());
            sampler.sampleVolume(SamplerContext.EMPTY_UNCACHED, a, volume);
            paper.sampleVolume(SamplerContext.EMPTY_UNCACHED, b, volume);
            org.junit.jupiter.api.Assertions.assertArrayEquals(b.values, a.values);
        }
        assertTrue(islands > 5000, "places near islands: " + islands);
    }
}
