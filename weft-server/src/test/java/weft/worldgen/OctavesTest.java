package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@link Octaves} against the noises of the game, bit for bit: columns against volumes, single points against single questions. */
class OctavesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Noise noise(final int n, final Random random) {
        if (n % 4 == 3) { // smeared, as in the shape of the ground
            return BlendedNoise.createFbm(new XoroshiroRandomSource(n), -(2 + random.nextInt(15)), 684.412 * (random.nextInt(4) == 0 ? 0.25 : 0.125) * (1 + random.nextInt(8)), random.nextBoolean() ? 0.99998474F : 12.75);
        }
        final DoubleArrayList amplitudes = new DoubleArrayList();
        for (int i = 1 + random.nextInt(8); i > 0; --i) {
            amplitudes.add(!amplitudes.isEmpty() && random.nextInt(4) == 0 ? 0.0 : random.nextDouble() * 2.0 + 0.01);
        }
        return NormalNoise.createParity(-10 + random.nextInt(12), amplitudes).create(n % 3 == 0 ? new LegacyRandomSource(n) : new XoroshiroRandomSource(n));
    }

    @Test
    void columnsAreThoseOfAVolume() {
        final Random random = new Random(7L + Long.getLong("weft.test.seed", 0L));
        final double[] scales = {0.0, 1.0, 0.25, 2.0 / 3.0, 171.103, 0.75, 1500.0, 684.412 / 80.0, 8.0};
        for (int n = 0; n < 400; ++n) {
            final Noise noise = noise(n, random);
            final Octaves octaves = Octaves.of(noise);
            final double xzScale = scales[random.nextInt(scales.length)];
            final double yScale = scales[random.nextInt(scales.length)];
            final int stepY = 1 << random.nextInt(4);
            final int step = 1 << random.nextInt(5);
            final int height = 1 + random.nextInt(130);
            final int range = new int[] {200, 100_000, 30_000_000}[random.nextInt(3)];
            final int minY = -64 + 8 * random.nextInt(20);
            final Octaves.Columns columns = octaves.columns(xzScale, yScale, minY, stepY, height);
            for (int t = 0; t < 4; ++t) {
                final DensityVolume volume = new DensityVolume(3, height, 2, random.nextInt(2 * range) - range, minY, random.nextInt(2 * range) - range, step, stepY, step);
                final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
                final float before = random.nextInt(3) == 0 ? random.nextFloat() : 0.0F;
                final float amplitude = random.nextInt(3) == 0 ? random.nextFloat() * 3.0F : 1.0F;
                buffer.fill(before);
                noise.addToVolume(buffer, volume, xzScale, yScale, amplitude);
                final long[] wanted = random.nextBoolean() ? null : new long[] {random.nextLong(), random.nextLong() & random.nextLong(), random.nextLong()};
                final float[] out = new float[height + 9];
                for (int z = 0; z < 2; ++z) {
                    for (int x = 0; x < 3; ++x) {
                        java.util.Arrays.fill(out, before);
                        columns.add(out, 5, volume.blockX(x), volume.blockZ(z), wanted, amplitude);
                        for (int y = -5; y < height + 4; ++y) {
                            final boolean asked = y >= 0 && y < height && (wanted == null || (wanted[y >> 6] >>> y & 1L) != 0L);
                            final float right = asked ? buffer.get(volume.indexUnchecked(x, y, z)) : before;
                            assertEquals(Float.floatToRawIntBits(right), Float.floatToRawIntBits(out[5 + y]), "noise " + n + " height " + y);
                        }
                    }
                }
            }
        }
    }

    @Test
    void pointsAreSingleQuestions() {
        final Random random = new Random(11L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 400; ++n) {
            final Noise noise = noise(n, random);
            final Octaves octaves = Octaves.of(noise);
            for (int t = 0; t < 60; ++t) {
                final double range = new double[] {3.0, 200.0, 40_000_000.0, 3.0E10}[t & 3];
                final double x = (random.nextDouble() - 0.5) * range;
                final double y = t % 5 == 0 ? 0.0 : (random.nextDouble() - 0.5) * Math.min(range, 5000.0);
                final double z = t % 7 == 0 ? (int)((random.nextDouble() - 0.5) * range) : (random.nextDouble() - 0.5) * range;
                final float value = octaves.at(x, y, z);
                assertEquals(Float.floatToRawIntBits(noise.get(x, y, z)), Float.floatToRawIntBits(value));
                assertEquals(Float.floatToRawIntBits(noise.get(x, 0.0, z)), Float.floatToRawIntBits(octaves.flat(x, z)));
                assertTrue(Math.abs(value) <= octaves.limit());
            }
        }
    }

    @Test
    void flatsAreSingleQuestions() {
        final Random random = new Random(23L + Long.getLong("weft.test.seed", 0L));
        final int[] edges = {0, -16, 29_999_984, -30_000_000, 16_777_200, -16_777_232, 33_554_416, -33_554_440, Integer.MAX_VALUE - 15, Integer.MIN_VALUE};
        final float[] out = new float[256];
        for (int n = 0; n < 1500; ++n) {
            final net.minecraft.world.level.levelgen.synth.Noise noise = noise(n, random);
            final Octaves octaves = Octaves.of(noise);
            final int minX = n % 4 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(60_000) - 30_000;
            final int minZ = n % 5 == 0 ? edges[random.nextInt(edges.length)] : random.nextInt(60_000) - 30_000;
            java.util.Arrays.fill(out, 7.0F);
            octaves.flats(minX, minZ, out);
            for (int i = 0; i < 256; ++i) {
                org.junit.jupiter.api.Assertions.assertEquals(noise.get(minX + (i & 15), 0.0, minZ + (i >> 4)), out[i]);
            }
        }
    }

    @Test
    void partsAddUpToTheWhole() {
        final Random random = new Random(19L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 200; ++n) {
            final Octaves octaves = Octaves.of(noise(n, random));
            final int layers = octaves.layers();
            final int k = random.nextInt(layers + 1);
            final int count = 1 + random.nextInt(60);
            final float[] whole = new float[count];
            final float[] two = new float[count];
            final float[] single = new float[count];
            octaves.columns(1.5, 0.7, -64, 8, count).add(whole, 0, 1000 * n, -777, null, 1.0F);
            octaves.part(0, k).columns(1.5, 0.7, -64, 8, count).add(two, 0, 1000 * n, -777, null, 1.0F);
            for (final float value : two) {
                assertTrue(Math.abs(value) <= octaves.part(0, k).limit());
            }
            octaves.part(k, layers).columns(1.5, 0.7, -64, 8, count).add(two, 0, 1000 * n, -777, null, 1.0F);
            for (int layer = 0; layer < layers; ++layer) {
                final float[] one = new float[count];
                octaves.part(layer, layer + 1).columns(1.5, 0.7, -64, 8, count).add(one, 0, 1000 * n, -777, null, 1.0F);
                for (int i = 0; i < count; ++i) {
                    single[i] += one[i];
                }
            }
            org.junit.jupiter.api.Assertions.assertArrayEquals(whole, two);
            org.junit.jupiter.api.Assertions.assertArrayEquals(whole, single);
        }
    }

    /** Ends of the world and of the numbers, columns of one height and of the highest world, masks with a single height. */
    @Test
    void extremes() {
        final Random random = new Random(13L + Long.getLong("weft.test.seed", 0L));
        final double[] values = {0.0, -0.0, 1.0E-300, 0.5, Math.nextDown(1.6777216E7), 1.6777216E7, -1.6777216E7, 3.3554432E7, 2.147483647E9, -1.0E15, 1.0E17, 1.0E300, Double.MAX_VALUE,
            Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN};
        final double[] scales = {-1.0, 1.0E-9, 1.0E9, 1.0E300, -3.7, 0.0};
        final int[] places = {0, -1, 15, -16, 29_999_999, -30_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE};
        final int[][] heights = {{-64, 8, 49}, {-2032, 1, 4064}, {0, 1, 1}, {2031, 1, 1}, {-2032, 4, 1016}, {-64, 1, 64}, {-64, 1, 65}};
        for (int n = 0; n < 60; ++n) {
            final Noise noise = noise(n, random);
            final Octaves octaves = Octaves.of(noise);
            for (int t = 0; t < 400; ++t) {
                final double x = values[random.nextInt(values.length)];
                final double y = values[random.nextInt(values.length)];
                final double z = values[random.nextInt(values.length)];
                assertEquals(Float.floatToIntBits(noise.get(x, y, z)), Float.floatToIntBits(octaves.at(x, y, z)), () -> x + " " + y + " " + z);
                assertEquals(Float.floatToIntBits(noise.get(x, 0.0, z)), Float.floatToIntBits(octaves.flat(x, z)), () -> x + " " + z);
                assertEquals(Float.floatToIntBits(noise.get(x, -0.0, z)), Float.floatToIntBits(octaves.flat(x, z)), () -> x + " " + z);
            }
            for (final int[] column : heights) {
                final double xzScale = scales[random.nextInt(scales.length)];
                final double yScale = scales[random.nextInt(scales.length)];
                final int count = column[2];
                final Octaves.Columns columns = octaves.columns(xzScale, yScale, column[0], column[1], count);
                final int x = places[random.nextInt(places.length)];
                final int z = places[random.nextInt(places.length)];
                final DensityBuffer buffer = DensityBuffer.createUnpooled(count);
                noise.addToVolume(buffer, new DensityVolume(1, count, 1, x, column[0], z, 1, column[1], 1), xzScale, yScale, 1.0F);
                final float[] all = new float[count];
                columns.add(all, 0, x, z, null, 1.0F);
                final int one = random.nextInt(count);
                final long[] wanted = new long[count + 63 >> 6];
                wanted[one >> 6] |= 1L << one;
                final float[] single = new float[count];
                columns.add(single, 0, x, z, wanted, 1.0F);
                final float[] none = new float[count];
                columns.add(none, 0, x, z, new long[wanted.length], 1.0F);
                for (int y = 0; y < count; ++y) {
                    assertEquals(Float.floatToIntBits(buffer.get(y)), Float.floatToIntBits(all[y]), "noise " + n + " height " + y);
                    assertEquals(Float.floatToIntBits(y == one ? buffer.get(y) : 0.0F), Float.floatToIntBits(single[y]), "noise " + n + " height " + y);
                    assertEquals(0, Float.floatToRawIntBits(none[y]));
                }
            }
        }
    }

    /** The limit of one octave, sought for on the way up from many places. */
    @Test
    void noOctaveIsAboveItsLimit() {
        final Random random = new Random(17L + Long.getLong("weft.test.seed", 0L));
        float most = 0.0F;
        for (int n = 0; n < 200; ++n) {
            final Noise noise = NormalNoise.createParity(0, 1.0).create(new XoroshiroRandomSource(n));
            final Octaves octaves = Octaves.of(noise);
            for (int t = 0; t < 40; ++t) {
                double x = random.nextDouble() * 256.0;
                double y = random.nextDouble() * 256.0;
                double z = random.nextDouble() * 256.0;
                float best = Math.abs(octaves.at(x, y, z));
                for (double step = 0.25; step > 0.001; step *= 0.93) {
                    final double x1 = x + (random.nextDouble() - 0.5) * step;
                    final double y1 = y + (random.nextDouble() - 0.5) * step;
                    final double z1 = z + (random.nextDouble() - 0.5) * step;
                    final float there = Math.abs(octaves.at(x1, y1, z1));
                    if (there > best) {
                        best = there;
                        x = x1;
                        y = y1;
                        z = z1;
                    }
                }
                most = Math.max(most, best / octaves.limit());
            }
        }
        assertTrue(most <= 1.0F, "most " + most);
    }
}
