package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.climate.BiomeColumns;
import weft.worldgen.climate.BiomeTree;

/** {@link BiomeTree} against the search of Paper, with the entry that was found before. */
class BiomeTreeTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Climate.Parameter range(final Random random, final int grid) {
        final long a = (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        final long b = random.nextInt(3) == 0 ? a : (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        return new Climate.Parameter(Math.min(a, b), Math.max(a, b));
    }

    /** Few different numbers, so that many entries are equally near. */
    private static List<Pair<Climate.ParameterPoint, Integer>> entries(final Random random, final int count, final int grid, final int depths) {
        final List<Climate.Parameter> depth = new ArrayList<>();
        for (int i = 0; i < depths; ++i) {
            depth.add(range(random, 10));
        }
        final List<Pair<Climate.ParameterPoint, Integer>> entries = new ArrayList<>();
        for (int i = 0; i < count; ++i) {
            entries.add(Pair.of(new Climate.ParameterPoint(range(random, grid), range(random, grid), range(random, grid), range(random, grid), depth.get(random.nextInt(depths)),
                range(random, grid), random.nextInt(4) == 0 ? random.nextInt(3) * 1000L : 0L), i));
        }
        return entries;
    }

    private static long number(final Random random, final int grid) {
        return switch (random.nextInt(6)) {
            case 0 -> random.nextInt(60001) - 30000;
            case 1 -> random.nextInt(200_000_001) - 100_000_000;
            default -> (random.nextInt(2 * grid + 1) - grid) * (20000L / grid);
        };
    }

    private static void compare(final List<Pair<Climate.ParameterPoint, Integer>> entries, final Random random, final int grid, final int questions) {
        final Climate.RTree<Integer> index = new Climate.ParameterList<>(entries).weft$index();
        final BiomeTree tree = index.weft$tree();
        assertTrue(tree != null);
        Climate.RTree.Leaf<Integer> last = null;
        for (int i = 0; i < questions; ++i) {
            if (random.nextInt(50) == 0) {
                last = random.nextBoolean() ? null : index.weft$leaf(random.nextInt(entries.size()));
            }
            final Climate.TargetPoint at = new Climate.TargetPoint(number(random, grid), number(random, grid), number(random, grid), number(random, grid), number(random, grid), number(random, grid));
            final Climate.RTree.Leaf<Integer> right = index.weft$paper(at, last);
            assertSame(right, index.weft$leaf(tree.nearest(last == null ? -1 : last.weft$place, at)));
            last = right;
        }
    }

    @Test
    void theSameEntryAsPaper() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.worldgen.climate.BiomeColumns.SWITCH.enabled()); // there is no tree without it
        final Random random = new Random(5L + Long.getLong("weft.test.seed", 0L));
        for (int n = 0; n < 300; ++n) {
            final int grid = new int[] {1, 2, 4, 10, 20000}[random.nextInt(5)];
            compare(entries(random, 2 + random.nextInt(random.nextInt(10) == 0 ? 1500 : 60), grid, 1 + random.nextInt(6)), random, grid, 300);
        }
    }

    @Test
    void theOverworld() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.worldgen.climate.BiomeColumns.SWITCH.enabled()); // there is no tree without it
        final List<Pair<Climate.ParameterPoint, Integer>> entries = new ArrayList<>();
        MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD).values()
            .forEach(pair -> entries.add(Pair.of(pair.getFirst(), entries.size())));
        assertEquals(1.0, entries.size() / 7600.0, 0.2);
        final Random random = new Random(6L + Long.getLong("weft.test.seed", 0L));
        compare(entries, random, 20000, 20000);
        compare(entries, random, 100, 20000);
    }

    @Test
    void numbersThatAreTooLargeGoPapersWay() {
        final Climate.Parameter zero = new Climate.Parameter(0L, 0L);
        final Climate.ParameterPoint point = new Climate.ParameterPoint(zero, zero, zero, zero, zero, new Climate.Parameter(0L, 1L << 40), 0L);
        final Climate.ParameterList<Integer> list = new Climate.ParameterList<>(List.of(Pair.of(point, 0), Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 5L), 1)));
        assertEquals(null, list.weft$index().weft$tree());
        assertEquals(0, list.findValue(new Climate.TargetPoint(0L, 0L, 0L, 0L, 0L, 7L)));
        final Climate.ParameterList<Integer> small = new Climate.ParameterList<>(List.of(Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 9L), 0), Pair.of(new Climate.ParameterPoint(zero, zero, zero, zero, zero, zero, 5L), 1)));
        assertEquals(1, small.findValue(new Climate.TargetPoint(Long.MAX_VALUE, 0L, Long.MIN_VALUE, 0L, 0L, 7L)));
    }

    private interface Point {
        float at(int x, int y, int z);
    }

    private static DensitySampler point(final Point point) {
        return new DensitySampler() {
            @Override
            public void sampleVolume(final SamplerContext context, final DensityBuffer out, final DensityVolume volume) {
                for (int z = 0; z < volume.sizeZ(); ++z) {
                    for (int x = 0; x < volume.sizeX(); ++x) {
                        for (int y = 0; y < volume.sizeY(); ++y) {
                            out.set(volume.indexUnchecked(x, y, z), point.at(volume.blockX(x), volume.blockY(y), volume.blockZ(z)));
                        }
                    }
                }
            }

            @Override
            public float sampleValue(final SamplerContext context, final int x, final int y, final int z) {
                return point.at(x, y, z);
            }
        };
    }

    /** Values that depend on the column, or on the cell. */
    private static DensitySampler.Bound values(final long seed, final int grid, final boolean flat) {
        final DensitySampler hashed = point((x, y, z) -> {
            final Random random = new Random(seed ^ x * 341873128712L ^ z * 132897987541L ^ (flat ? 0L : y * 42317861L));
            return number(random, grid) / 10000.0F;
        });
        final DensitySampler line = point((x, y, z) -> (float)(((x + z & 31) - 8 - y) * 2 / grid) * grid / 16.0F);
        return (flat ? new SliceFunction.YSampler(hashed, (int)(seed & 3)) : (seed & 1L) == 0L ? hashed : line).bind(SamplerContext.EMPTY_UNCACHED);
    }

    @Test
    void columnsAreSingleQuestions() {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.worldgen.climate.BiomeColumns.SWITCH.enabled()); // there is no tree without it
        final Random random = new Random(8L + Long.getLong("weft.test.seed", 0L));
        final NoiseRouter router = new NoiseRouter(DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero(), DensityFunctions.zero());
        final RandomState state = new RandomState(net.minecraft.data.registries.VanillaRegistries.createWorldLookup().lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 1L, false, router,
            new net.minecraft.world.level.levelgen.VerticalAnchor.Context(-64, 384, 63));
        int ties = 0;
        for (int n = 0; n < 1500; ++n) {
            final int grid = new int[] {1, 2, 4, 20000}[random.nextInt(4)];
            final List<Pair<Climate.ParameterPoint, Holder<Biome>>> entries = new ArrayList<>();
            entries(random, 2 + random.nextInt(80), grid, 1 + random.nextInt(6)).forEach(pair -> entries.add(Pair.of(pair.getFirst(), Holder.direct(null))));
            final Climate.ParameterList<Holder<Biome>> list = new Climate.ParameterList<>(entries);
            final Climate.RTree<Holder<Biome>> index = list.weft$index();
            final Climate.Sampler sampler = new Climate.Sampler(values(random.nextInt(), grid, true), values(random.nextInt(), grid, true), values(random.nextInt(), grid, true), values(random.nextInt(), grid, true),
                values(random.nextInt(), grid, false), values(random.nextInt(), grid, true));
            final int minX = random.nextInt(2000) - 1000;
            final int minY = random.nextInt(40) - 20;
            final int minZ = random.nextInt(2000) - 1000;
            final int sizeX = 1 + random.nextInt(4);
            final int sizeY = 1 + random.nextInt(20);
            final int sizeZ = 1 + random.nextInt(4);
            final NoiseBiomeResolver columns = BiomeColumns.of(MultiNoiseBiomeSource.createFromList(list), sampler, state, minX, minY, minZ, sizeX, sizeY, sizeZ);
            assertTrue(columns instanceof BiomeColumns);
            Climate.RTree.Leaf<Holder<Biome>> last = random.nextBoolean() ? null : index.weft$leaf(random.nextInt(entries.size()));
            index.weft$last().leaf = last;
            for (int i = 0; i < 400; ++i) {
                final int x = minX + random.nextInt(sizeX);
                final int y = minY + random.nextInt(sizeY);
                final int z = minZ + random.nextInt(sizeZ);
                final Climate.TargetPoint at = sampler.sample(x, y, z);
                columns.getNoiseBiome(x, y, z);
                last = index.weft$paper(at, last);
                assertSame(last, index.weft$last().leaf);
                ties += index.weft$paper(at, null) == last ? 0 : 1;
            }
        }
        assertTrue(ties > 500, "ties " + ties);
    }
}
