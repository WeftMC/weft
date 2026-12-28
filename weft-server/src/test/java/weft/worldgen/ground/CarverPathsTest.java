package weft.worldgen.ground;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.UniformFloat;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.heightproviders.UniformHeight;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The ways of the carvers, gone once and used for many chunks, against the carvers of the game that go for each chunk. */
class CarverPathsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static WorldGenerationContext context(final int minY, final int height) {
        final net.minecraft.world.level.chunk.ChunkGenerator generator = Mockito.mock(net.minecraft.world.level.chunk.ChunkGenerator.class);
        Mockito.when(generator.getMinY()).thenReturn(minY);
        Mockito.when(generator.getGenDepth()).thenReturn(height);
        Mockito.when(generator.getSeaLevel()).thenReturn(63);
        return new WorldGenerationContext(generator, LevelHeightAccessor.create(minY, height));
    }

    private static FloatProvider number(final Random random, final float from, final float to, final boolean wild) {
        if (wild && random.nextInt(4) == 0) {
            return ConstantFloat.of(new float[] {0.0F, -1.0F, 40.0F, 1.0e6F, -300.0F, 1.0e30F, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN, Float.MIN_VALUE, -0.0F}[random.nextInt(11)]);
        }
        final float a = from + random.nextFloat() * (to - from);
        return random.nextInt(3) == 0 ? ConstantFloat.of(a) : UniformFloat.of(Math.min(a, to), to + 0.01F);
    }

    private static HeightProvider height(final Random random, final int minY, final int height) {
        return random.nextInt(4) == 0 ? ConstantHeight.of(VerticalAnchor.absolute(minY + random.nextInt(height)))
            : UniformHeight.of(VerticalAnchor.absolute(minY - 5 + random.nextInt(height / 2)), VerticalAnchor.absolute(minY + height / 2 + random.nextInt(height / 2 + 10)));
    }

    private static WorldCarver carver(final Random random, final int minY, final int height, final boolean wild) {
        final float probability = 0.05F + random.nextFloat() * 0.6F;
        if (random.nextInt(3) == 0) {
            return new CanyonWorldCarver(probability, height(random, minY, height), number(random, -0.125F, 0.125F, wild),
                new CanyonWorldCarver.Shape(number(random, 0.75F, 1.0F, false), number(random, 0.0F, 6.0F, wild), 1 + random.nextInt(4), number(random, 0.75F, 1.0F, wild),
                    random.nextInt(3) == 0 ? 0.5F : 1.0F, random.nextInt(3) == 0 ? 2.0F : 0.0F, number(random, 0.5F, 4.0F, wild)));
        }
        return new CaveWorldCarver(probability, height(random, minY, height), random.nextInt(3) == 0 ? ConstantInt.of(random.nextInt(4)) : UniformInt.of(0, 1 + random.nextInt(8)),
            number(random, 0.0F, 3.0F, wild), random.nextBoolean(), number(random, 0.1F, 0.9F, wild), number(random, 0.7F, 1.4F, wild), number(random, 0.8F, 1.3F, wild),
            number(random, 0.5F, 5.0F, wild), number(random, -1.0F, random.nextInt(5) == 0 ? 1.0F : -0.4F, false));
    }

    /** What the game does for a chunk. */
    private static CarvedBlocks direct(final long seed, final List<Holder<WorldCarver>> carvers, final WorldGenerationContext context, final ChunkPos chunk, final ChunkPos start) {
        final CarvedBlocks blocks = blocks(context, chunk);
        final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        int index = 0;
        for (final Holder<WorldCarver> carver : carvers) {
            random.setLargeFeatureSeed(seed + index++, start.x(), start.z());
            if (carver.value().isStartChunk(random)) {
                carver.value().carve(context, random, chunk, start, blocks);
            }
        }
        return blocks;
    }

    private static CarvedBlocks blocks(final WorldGenerationContext context, final ChunkPos chunk) {
        final int minY = context.getMinGenY();
        return new CarvedBlocks(chunk.getMinBlockX(), chunk.getMinBlockZ(), minY, minY + 1, minY + context.getGenDepth() - 8);
    }

    private static void sameBlocks(final boolean wild, final int rounds, final long start) {
        final Random random = new Random(start + Long.getLong("weft.test.seed", 0L));
        int carved = 0;
        int kept = 0;
        for (int n = 0; n < rounds; ++n) {
            final int minY = -64 + 16 * random.nextInt(5);
            final int height = 16 * (1 + random.nextInt(24));
            final WorldGenerationContext context = context(minY, height);
            final List<Holder<WorldCarver>> carvers = new ArrayList<>();
            for (int i = random.nextInt(4); i >= 0; --i) {
                carvers.add(Holder.direct(carver(random, minY, height, wild)));
            }
            final long seed = random.nextLong();
            final int range = new int[] {20, 5000, 1_874_990}[random.nextInt(3)];
            final int x = random.nextInt(2 * range) - range;
            final int z = random.nextInt(2 * range) - range;
            final CarverPaths paths = CarverPaths.of(seed, x, z, carvers, context);
            if (paths.direct) {
                continue;
            }
            ++kept;
            for (int dx = -9; dx <= 9; ++dx) {
                for (int dz = -9; dz <= 9; ++dz) {
                    if (dx * dx + dz * dz > 20 && random.nextInt(6) != 0) {
                        continue;
                    }
                    final ChunkPos chunk = new ChunkPos(x + dx, z + dz);
                    final CarvedBlocks right = direct(seed, carvers, context, chunk, new ChunkPos(x, z));
                    final CarvedBlocks ours = blocks(context, chunk);
                    ours.add(paths);
                    assertFalse(right.outside);
                    assertTrue(right.same(ours), "round " + n + ", chunk " + dx + " " + dz + " of " + x + " " + z + ", carvers " + carvers);
                    for (int i = 0; i < 4; ++i) {
                        assertEquals(right.columns[i], ours.columns[i]);
                    }
                    carved += right.isEmpty() ? 0 : 1;
                }
            }
        }
        assertTrue(kept > rounds / 2, "only " + kept);
        assertTrue(carved > rounds, "only " + carved);
    }

    @Test
    void theSameBlocks() {
        sameBlocks(false, 400, 11L);
    }

    @Test
    void theSameBlocksWithNumbersThatNobodyWouldUse() {
        sameBlocks(true, 900, 12L);
    }

    /** Such an ellipsoid has no sides and no top, and the game looks for it at the middle of the world. */
    @Test
    void radiusThatIsNoNumber() {
        final WorldGenerationContext context = context(-64, 384);
        for (final float radius : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.0F}) {
            final List<Holder<WorldCarver>> carvers = List.of(Holder.direct(new CaveWorldCarver(1.0F, ConstantHeight.of(VerticalAnchor.absolute(40)), ConstantInt.of(2), ConstantFloat.of(2.0F), false,
                ConstantFloat.of(0.5F), ConstantFloat.of(radius), ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), ConstantFloat.of(-0.7F))));
            int carved = 0;
            for (int n = 0; n < 40; ++n) {
                final ChunkPos start = new ChunkPos(n % 5 - 2, n / 5 - 4);
                final CarverPaths paths = CarverPaths.of(n, start.x(), start.z(), carvers, context);
                assertFalse(paths.direct);
                for (int i = 0; i < 9; ++i) {
                    final ChunkPos chunk = new ChunkPos(i % 3 - 1, i / 3 - 1);
                    final CarvedBlocks right = direct(n, carvers, context, chunk, start);
                    final CarvedBlocks ours = blocks(context, chunk);
                    ours.add(paths);
                    assertTrue(right.same(ours), "radius " + radius + ", chunk " + chunk + " from " + start);
                    carved += right.isEmpty() ? 0 : 1;
                }
            }
            assertTrue(carved > 0 || radius == 0.0F, "nothing with " + radius);
        }
    }

    @Test
    void foundOnlyForTheSame() {
        final WorldGenerationContext context = context(-64, 384);
        final List<Holder<WorldCarver>> carvers = List.of();
        final CarverPaths paths = CarverPaths.of(1L, 5, -70, carvers, context);
        assertTrue(paths.is(5, -70, carvers, context));
        assertFalse(paths.is(5 + 64, -70, carvers, context));
        assertFalse(paths.is(5, -70, new ArrayList<>(), context));
        assertFalse(paths.is(5, -70, carvers, context(-64, 368)));
        assertEquals(0, paths.count);
    }
}
