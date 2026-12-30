package net.minecraft.world.level.levelgen.carver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.UniformFloat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.heightproviders.UniformHeight;
import org.jspecify.annotations.Nullable;
import org.mockito.Mockito;

/** For the test of {@link WeftCarverPaths}, which cannot be seen from other packages. */
public final class CarverPathsCheck {

    private CarverPathsCheck() {
    }

    private static CarvingContext context(final int minY, final int height) {
        final NoiseBasedChunkGenerator generator = Mockito.mock(NoiseBasedChunkGenerator.class);
        Mockito.when(generator.getMinY()).thenReturn(minY);
        Mockito.when(generator.getGenDepth()).thenReturn(height);
        return new CarvingContext(generator, null, LevelHeightAccessor.create(minY, height), null, null, null, null);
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

    /** The carvers of the game, which say where they would carve. Null: this is the carver itself. */
    private static WorldCarver<CaveCarverConfiguration> cave(final boolean nether, final @Nullable List<Object> to) {
        if (to == null) {
            return nether ? new NetherWorldCarver(CaveCarverConfiguration.CODEC) : new CaveWorldCarver(CaveCarverConfiguration.CODEC);
        }
        return nether ? new NetherWorldCarver(CaveCarverConfiguration.CODEC) {
            @Override
            protected boolean carveEllipsoid(
                final CarvingContext context, final CaveCarverConfiguration config, final ChunkAccess chunk, final Function<BlockPos, Holder<Biome>> biomes, final Aquifer aquifer,
                final double x, final double y, final double z, final double horizontal, final double vertical, final CarvingMask mask, final CarveSkipChecker skip
            ) {
                add(to, chunk.getPos(), config, x, y, z, horizontal, vertical);
                return false;
            }
        } : new CaveWorldCarver(CaveCarverConfiguration.CODEC) {
            @Override
            protected boolean carveEllipsoid(
                final CarvingContext context, final CaveCarverConfiguration config, final ChunkAccess chunk, final Function<BlockPos, Holder<Biome>> biomes, final Aquifer aquifer,
                final double x, final double y, final double z, final double horizontal, final double vertical, final CarvingMask mask, final CarveSkipChecker skip
            ) {
                add(to, chunk.getPos(), config, x, y, z, horizontal, vertical);
                return false;
            }
        };
    }

    private static WorldCarver<CanyonCarverConfiguration> canyon(final @Nullable List<Object> to) {
        return to == null ? new CanyonWorldCarver(CanyonCarverConfiguration.CODEC) : new CanyonWorldCarver(CanyonCarverConfiguration.CODEC) {
            @Override
            protected boolean carveEllipsoid(
                final CarvingContext context, final CanyonCarverConfiguration config, final ChunkAccess chunk, final Function<BlockPos, Holder<Biome>> biomes, final Aquifer aquifer,
                final double x, final double y, final double z, final double horizontal, final double vertical, final CarvingMask mask, final CarveSkipChecker skip
            ) {
                add(to, chunk.getPos(), config, x, y, z, horizontal, vertical);
                return false;
            }
        };
    }

    /** Only what can reach a block of the chunk. */
    private static void add(final List<Object> to, final ChunkPos pos, final CarverConfiguration config, final double x, final double y, final double z, final double horizontal, final double vertical) {
        final WeftCarverPaths.Reached reached = new WeftCarverPaths.Reached(null, pos);
        reached.start(config, false);
        reached.ellipsoid(x, y, z, horizontal, vertical, 0.0, null);
        to.addAll(reached.all.isEmpty() ? List.of() : reached.all.subList(0, 6)); // without the shape, of which the game has only a function
    }

    private record Choice(boolean isCanyon, boolean nether, CarverConfiguration config) {
        @SuppressWarnings({"unchecked", "rawtypes"})
        ConfiguredWorldCarver<?> carver(final @Nullable List<Object> to) {
            return new ConfiguredWorldCarver(this.isCanyon ? canyon(to) : cave(this.nether, to), this.config);
        }
    }

    private static Choice choice(final Random random, final int minY, final int height, final boolean wild) {
        final float probability = 0.05F + random.nextFloat() * 0.6F;
        final VerticalAnchor lava = VerticalAnchor.aboveBottom(8);
        if (random.nextInt(3) == 0) {
            return new Choice(true, false, new CanyonCarverConfiguration(probability, height(random, minY, height), number(random, 0.5F, 4.0F, wild), lava, CarverDebugSettings.DEFAULT, HolderSet.direct(),
                number(random, -0.125F, 0.125F, wild),
                new CanyonCarverConfiguration.CanyonShapeConfiguration(number(random, 0.75F, 1.0F, false), number(random, 0.0F, 6.0F, wild), 1 + random.nextInt(4), number(random, 0.75F, 1.0F, wild),
                    random.nextInt(3) == 0 ? 0.5F : 1.0F, random.nextInt(3) == 0 ? 2.0F : 0.0F)));
        }
        return new Choice(false, random.nextInt(3) == 0, new CaveCarverConfiguration(probability, height(random, minY, height), number(random, 0.1F, 0.9F, wild), lava, HolderSet.direct(),
            number(random, 0.7F, 1.4F, wild), number(random, 0.8F, 1.3F, wild), number(random, -1.0F, random.nextInt(5) == 0 ? 1.0F : -0.4F, false)));
    }

    public static void sameEllipsoids(final boolean wild, final int rounds, final long start) {
        final Random random = new Random(start + Long.getLong("weft.test.seed", 0L));
        final WorldgenRandom numbers = new WorldgenRandom(new LegacyRandomSource(0L));
        int reached = 0;
        int kept = 0;
        int chunks = 0;
        for (int n = 0; n < rounds; ++n) {
            final int minY = -64 + 16 * random.nextInt(5);
            final int height = 16 * (1 + random.nextInt(24));
            final CarvingContext context = context(minY, height);
            final List<Choice> choices = new ArrayList<>();
            for (int i = random.nextInt(4); i >= 0; --i) {
                choices.add(choice(random, minY, height, wild));
            }
            @SuppressWarnings("unchecked")
            final Holder<ConfiguredWorldCarver<?>>[] carvers = choices.stream().map(choice -> Holder.<ConfiguredWorldCarver<?>>direct(choice.carver(null))).toArray(Holder[]::new);
            final long seed = random.nextLong();
            final int range = new int[] {20, 5000, 1_874_990}[random.nextInt(3)];
            final int x = random.nextInt(2 * range) - range;
            final int z = random.nextInt(2 * range) - range;
            final WeftCarverPaths paths = WeftCarverPaths.make(seed, x, z, carvers, carvers, context, numbers);
            if (paths.direct) {
                continue;
            }
            ++kept;
            for (int dx = -9; dx <= 9; ++dx) {
                for (int dz = -9; dz <= 9; ++dz) {
                    if (dx * dx + dz * dz > 20 && random.nextInt(6) != 0) {
                        continue;
                    }
                    final ChunkPos pos = new ChunkPos(x + dx, z + dz);
                    final ChunkAccess chunk = Mockito.mock(ProtoChunk.class, Mockito.withSettings().stubOnly());
                    Mockito.when(chunk.getPos()).thenReturn(pos);
                    final List<Object> right = new ArrayList<>();
                    for (int i = 0; i < choices.size(); ++i) {
                        final ConfiguredWorldCarver<?> carver = choices.get(i).carver(right);
                        numbers.setLargeFeatureSeed(seed + i, x, z);
                        if (carver.isStartChunk(numbers)) {
                            carver.carve(context, chunk, null, numbers, null, new ChunkPos(x, z), null);
                        }
                    }
                    final WeftCarverPaths.Reached ours = new WeftCarverPaths.Reached(context, pos);
                    if (paths.touches(pos)) {
                        paths.play(ours, pos);
                    }
                    final List<Object> found = new ArrayList<>();
                    for (int i = 0; i < ours.all.size(); i += 8) {
                        found.addAll(ours.all.subList(i, i + 6));
                    }
                    assertEquals(right, found, "round " + n + ", chunk " + dx + " " + dz + " of " + x + " " + z);
                    assertTrue(paths.same(pos, carvers, context, numbers), "round " + n + ", the shape in chunk " + dx + " " + dz + " of " + x + " " + z);
                    reached += right.size() / 6;
                    ++chunks;
                }
            }
        }
        System.out.println("carver paths: " + kept + " of " + rounds + " starts kept, " + chunks + " chunks, " + reached + " ellipsoids compared");
        assertTrue(kept > rounds / 2, "only " + kept);
        assertTrue(reached > 10 * rounds, "only " + reached);
    }

    public static void foundOnlyForTheSame() {
        final CarvingContext context = context(-64, 384);
        @SuppressWarnings("unchecked")
        final Holder<ConfiguredWorldCarver<?>>[] none = new Holder[0];
        final WeftCarverPaths paths = WeftCarverPaths.make(1L, 5, -70, none, none, context, new WorldgenRandom(new LegacyRandomSource(0L)));
        assertTrue(paths.is(1L, 5, -70, none, context));
        assertFalse(paths.is(2L, 5, -70, none, context));
        assertFalse(paths.is(1L, 5 + 64, -70, none, context));
        assertFalse(paths.is(1L, 5, -70, new Object(), context));
        assertFalse(paths.is(1L, 5, -70, none, context(-64, 368)));
        assertEquals(0, paths.count);
        assertFalse(paths.direct);
    }
}
