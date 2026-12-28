package weft.worldgen.ground;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.junit.jupiter.api.Test;

/** {@link Numbers} against the random sources of the game. */
class NumbersTest {

    private static void same(final PositionalRandomFactory factory, final int kind, final Random random) {
        final Draws draws = new Draws(factory);
        assertEquals(kind, draws.kind);
        final Numbers ours = new Numbers();
        final int[] ends = {0, -1, 1, 15, 16, -64, 319, 30_000_000, -30_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (int n = 0; n < 2000; ++n) {
            final int x = n % 3 == 0 ? ends[random.nextInt(ends.length)] : random.nextInt();
            final int y = n % 3 == 1 ? random.nextInt(400) - 64 : ends[random.nextInt(ends.length)];
            final int z = n % 5 == 0 ? ends[random.nextInt(ends.length)] : random.nextInt();
            final RandomSource right = factory.at(x, y, z);
            ours.at(draws, x, y, z);
            for (int i = 0; i < 6; ++i) {
                if (random.nextBoolean()) {
                    assertEquals(right.nextFloat(), ours.nextFloat());
                } else {
                    assertEquals(right.nextDouble(), ours.nextDouble());
                }
            }
            final float chance = random.nextInt(4) == 0 ? new float[] {0.0F, 1.0F, -0.5F, 1.5F, Float.MIN_VALUE, 0.99999994F}[random.nextInt(6)] : random.nextFloat();
            final double exact = random.nextBoolean() ? chance : chance + random.nextDouble() * 1.0e-9;
            assertEquals(factory.at(x, y, z).nextFloat() < exact, first(ours, draws, x, y, z) < Draws.limit(exact));
        }
    }

    private static long first(final Numbers numbers, final Draws draws, final int x, final int y, final int z) {
        numbers.at(draws, x, y, z);
        return numbers.next24();
    }

    @Test
    void theSameNumbers() {
        final Random random = new Random(5L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 40; ++n) {
            same(new XoroshiroRandomSource(random.nextLong()).forkPositional(), Draws.XOROSHIRO, random);
            same(new LegacyRandomSource(random.nextLong()).forkPositional(), Draws.LEGACY, random);
        }
        same(new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(0L, 0L), Draws.XOROSHIRO, random);
        same(new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(Long.MIN_VALUE, -1L), Draws.XOROSHIRO, random);
        same(new LegacyRandomSource.LegacyPositionalRandomFactory(Long.MIN_VALUE), Draws.LEGACY, random);
    }

    @Test
    void limitsAreExact() {
        final Random random = new Random(6L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 200_000; ++n) {
            final long bits = random.nextInt(1 << 24);
            final double chance = n % 2 == 0 ? random.nextDouble() : (bits + random.nextInt(3) - 1) * 0x1.0p-24;
            assertEquals(bits * 5.9604645E-8F < chance, bits < Draws.limit(chance));
        }
    }

    @Test
    void anotherFactory() {
        final PositionalRandomFactory legacy = new LegacyRandomSource(9L).forkPositional();
        same(new PositionalRandomFactory() {
            @Override
            public RandomSource fromSeed(final long seed) {
                return legacy.fromSeed(seed);
            }

            @Override
            public RandomSource fromHashOf(final String name) {
                return legacy.fromHashOf(name);
            }

            @Override
            public RandomSource at(final int x, final int y, final int z) {
                return legacy.at(x, y, z);
            }

            @Override
            public void parityConfigString(final StringBuilder sb) {
                legacy.parityConfigString(sb);
            }
        }, Draws.OTHER, new Random(8L + Long.getLong("weft.test.seed", 0L)));
    }
}
