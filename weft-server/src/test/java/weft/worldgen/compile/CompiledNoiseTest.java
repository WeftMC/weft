package weft.worldgen.compile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DistanceMetric;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.Beards;

/** Density functions as Weft reads them against the samplers of the game: at points, their limits, whole chunks, and the fluids. */
class CompiledNoiseTest {

    /** For longer runs with other numbers. */
    private static final int TIMES = Integer.getInteger("weft.test.times", 1);
    private static final long SEED = Long.getLong("weft.test.seed", 0L);

    private static HolderLookup.Provider lookup;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        lookup = VanillaRegistries.createWorldLookup();
    }

    private static RandomState state(final long seed, final boolean legacy) {
        final NoiseGeneratorSettings settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(legacy ? NoiseGeneratorSettings.NETHER : NoiseGeneratorSettings.OVERWORLD).value();
        return RandomState.create(lookup.lookupOrThrow(Registries.NOISE), seed, settings);
    }

    /** Near, far and at the end of the world. */
    private static int block(final Random random) {
        return switch (random.nextInt(4)) {
            case 0 -> random.nextInt(64) - 32;
            case 1 -> 29_999_984 + random.nextInt(16);
            case 2 -> -30_000_000 + random.nextInt(16);
            default -> random.nextInt(2_000_000) - 1_000_000;
        };
    }

    /** The same number. The sign of a 0 may be another one: nothing asks for it, and functions that divide by 0 are not read. */
    private static void same(final float expected, final float found, final Supplier<String> what) {
        assertTrue(expected == found, () -> expected + " expected, but it was " + found + ": " + what.get());
    }

    @Test
    void pointsAndLimits() {
        final Random random = new Random(11L + SEED);
        final RandomState[] states = {state(5L, false), state(-77L, true)};
        final RandomFunctions functions = new RandomFunctions(lookup, random);
        int known = 0;
        int inOneWay = 0;
        for (int n = 0; n < 3000 * TIMES; ++n) {
            final RandomState state = states[n & 1];
            final DensityFunction function = functions.tree(random.nextInt(7), functions::leaf);
            final Reader reader = new Reader(state, false);
            final Node node;
            try {
                node = reader.read(function);
            } catch (final Node.Unknown unknown) {
                continue;
            }
            ++known;
            final Points points = new Points(new Points.Shared(reader.nodes()));
            final DensitySamplerSet samplers = state.samplersWithContext(SamplerContext.EMPTY_UNCACHED);
            for (int t = 0; t < 12; ++t) {
                final int x = block(random);
                final int z = block(random);
                points.move(x, 0, z, true);
                final int minY = random.nextInt(400) - 100;
                for (int i = 0; i < 4; ++i) {
                    final int y = i == 3 ? -2032 + random.nextInt(4064) : minY + i * 8;
                    points.height(y);
                    final boolean positive = points.positive(node);
                    final float value = points.at(node);
                    same(samplers.sampleValue(function, x, y, z), value, () -> x + " " + y + " " + z + " " + function);
                    assertEquals(value > 0.0F, positive);
                    assertTrue(node.lo <= value && value <= node.hi, () -> node.lo + " <= " + value + " <= " + node.hi + " " + function);
                }
                if (node.same) { // a volume gives the same
                    ++inOneWay;
                    final DensityVolume volume = new DensityVolume(2, 5, 2, x, minY, z, 4, 8, 4);
                    final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
                    samplers.get(function).sampleVolume(buffer, volume);
                    for (int i = 0; i < 20; ++i) {
                        points.move(x + (i / 5 & 1) * 4, minY + i % 5 * 8, z + (i / 10) * 4, true);
                        same(buffer.get(volume.indexUnchecked(i / 5 & 1, i % 5, i / 10)), points.at(node), () -> x + " " + minY + " " + z + " " + function);
                    }
                }
            }
        }
        assertTrue(known > 1500 && inOneWay > 1500, known + " " + inOneWay);
    }

    private static Beardifier beard(final Random random, final int x, final int z, final int minY, final int height) {
        final List<Beardifier.Rigid> pieces = new ArrayList<>();
        BoundingBox all = null;
        for (int i = random.nextInt(6); i >= 0; --i) {
            final int minX = x + random.nextInt(56) - 28;
            final int y = minY + random.nextInt(height);
            final int minZ = z + random.nextInt(56) - 28;
            final BoundingBox box = new BoundingBox(minX, y, minZ, minX + random.nextInt(20), y + random.nextInt(8), minZ + random.nextInt(20));
            pieces.add(new Beardifier.Rigid(box, TerrainAdjustment.values()[random.nextInt(5)], random.nextInt(3)));
            all = all == null ? box : BoundingBox.encapsulating(all, box);
        }
        return new Beardifier(pieces, List.of(), all.inflatedBy(24));
    }

    /** A program at work on one chunk: whole cells, signs and values of blocks. Counts cells that are solid, open and neither. */
    private static void chunk(final Random random, final RandomState state, final DensityFunction function, final Program program, final Work[] works, final Rows rows, final int minX, final int minZ,
                              final int minY, final int height, final Beardifier beard, final int[] cells) {
        final DensityVolume volume = new DensityVolume(16, height, 16, minX, minY, minZ);
        final DensityBuffer paper = DensityBuffer.createUnpooled(volume.size());
        final ContextMap fields = beard == null ? ContextMap.EMPTY : ContextMap.builder().set(Beardifier.CONTEXT_KEY, beard).build();
        state.samplersWithContext(SamplerContext.builder().setUserFields(fields).enableCaches().build()).get(function).sampleVolume(paper, volume);
        final boolean exactFirst = random.nextInt(4) == 0;
        for (final Work work : works) {
            work.begin(minX, minZ, rows, beard == null ? null : Beards.of(beard));
            work.take();
            if (random.nextInt(4) == 0) {
                work.peek(random.nextInt(work.solid.length));
            }
            if (!exactFirst) {
                work.decide(0, work.solid.length, work.all());
            }
            for (int round = 0; round < 2; ++round) { // first signs, then exact values of some cells
                final long[] exact = new long[work.solid.length];
                if (round == 1) {
                    for (int column = 0; column < exact.length; ++column) {
                        exact[column] = random.nextLong() & random.nextLong() & work.all();
                        work.value(column, exact[column]);
                    }
                    work.settleValues();
                }
                for (int column = 0; column < work.solid.length; ++column) {
                    for (int c = 0; c < work.slab.cells; ++c) {
                        final boolean solid = (work.solid[column] >>> c & 1L) != 0L;
                        final boolean open = (work.open[column] >>> c & 1L) != 0L;
                        final boolean values = (exact[column] >>> c & 1L) != 0L;
                        if (round == 1 && !values || exactFirst && round == 0) {
                            continue;
                        }
                        ++cells[solid ? 0 : open ? 1 : 2];
                        final float[] blocks = values || !solid && !open ? work.blocks(column, c, !values) : null;
                        for (int i = 0; i < program.cellXz * program.cellXz * program.cellY; ++i) {
                            final int y = work.slab.minY - minY + c * program.cellY + i % program.cellY;
                            final int x = column % program.across * program.cellXz + i / program.cellY % program.cellXz;
                            final int z = column / program.across * program.cellXz + i / program.cellY / program.cellXz;
                            final float right = paper.get(volume.indexUnchecked(x, y, z));
                            if (values) {
                                same(right, blocks[i], () -> "value " + x + " " + y + " " + z + " " + function);
                            }
                            assertEquals(right > 0.0F, blocks == null ? solid : blocks[i] > 0.0F, () -> "sign " + x + " " + y + " " + z + " " + function);
                        }
                    }
                }
            }
            work.share();
            work.end();
        }
    }

    /** What is filled for a chunk: cells as a whole, signs, and exact values, in all worlds of the game and in random ones. */
    @Test
    void blocksOfChunks() {
        final Random random = new Random(12L + SEED);
        final RandomFunctions functions = new RandomFunctions(lookup, random);
        final List<NoiseGeneratorSettings> worlds = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).listElements().map(holder -> holder.value()).toList();
        final int[] cells = new int[3];
        int known = 0;
        for (int n = 0; n < 900 * TIMES; ++n) {
            final NoiseGeneratorSettings world = worlds.get(n % worlds.size());
            final boolean own = n >= 100;
            final int cellXz = 4 << random.nextInt(3);
            final int cellY = new int[] {8, 8, 4, 2, 16}[random.nextInt(5)];
            final DensityFunction function = own
                ? functions.tree(1 + random.nextInt(5), () -> switch (random.nextInt(8)) {
                    case 0 -> DensityFunctions.beardifier();
                    case 1 -> DensityFunctions.yClampedGradient(random.nextInt(100) - 50, 60 + random.nextInt(100), random.nextFloat() * 2.0F - 1.0F, random.nextFloat() * 2.0F - 1.0F);
                    case 2 -> DensityFunctions.constant(random.nextFloat() - 0.5F);
                    default -> DensityFunctions.interpolated(functions.tree(random.nextInt(5), functions::leaf), cellXz, cellY);
                })
                : world.noiseRouter().finalDensity();
            final RandomState state = own ? state(n, random.nextInt(4) == 0) : RandomState.create(lookup.lookupOrThrow(Registries.NOISE), n, world);
            final int minY = own ? -2032 + 16 * random.nextInt(150) : world.noiseSettings().minY();
            final int height = own ? 16 * (1 + random.nextInt(random.nextInt(10) == 0 ? 100 : 12)) : world.noiseSettings().height();
            final Reader reader = new Reader(state, false);
            final List<Node> flats = new ArrayList<>();
            final Program program;
            final Points points;
            try {
                final Node node = reader.read(function);
                points = new Points(new Points.Shared(reader.nodes()));
                program = new Program(node, minY, height, 0, flats, points);
            } catch (final Node.Unknown unknown) {
                assertTrue(own, () -> n(world) + ": " + unknown.getMessage());
                continue;
            }
            ++known;
            final Rows.Layout layout = new Rows.Layout(List.of(flats));
            program.place(layout);
            final Rows rows = new Rows(layout, 5);
            final Work[] works = new Work[program.slabs.length];
            for (int i = 0; i < works.length; ++i) {
                works[i] = new Work(program, i, points, new Edges());
            }
            int minX = 0;
            int minZ = 0;
            for (int t = 0; t < 5; ++t) {
                if (t == 0) {
                    minX = block(random) >> 4 << 4;
                    minZ = block(random) >> 4 << 4;
                } else { // next to the one before
                    minX += 16 * (random.nextInt(3) - 1);
                    minZ += 16 * (random.nextInt(3) - 1);
                }
                chunk(random, state, function, program, works, rows, minX, minZ, minY, height, random.nextInt(3) == 0 ? null : beard(random, minX, minZ, minY, height), cells);
            }
        }
        assertTrue(known > 300 && cells[2] > 10000 && (!CompiledNoise.CELLS.enabled() || cells[0] > 10000 && cells[1] > 10000), known + " " + cells[0] + " " + cells[1] + " " + cells[2]);
    }

    private static String n(final NoiseGeneratorSettings world) {
        return world.noiseSettings().toString();
    }

    /** Such levels of fluids are at the end of what an int can be, and the sum of two of them is somewhere else: then the game has walls in the middle of the air. */
    private static DensityFunction extreme(final Random random, final float size) {
        return DensityFunctions.mul(DensityFunctions.constant(random.nextBoolean() ? size : -size), DensityFunctions.constant(new float[] {1.0F, 0.4F, 1.0E20F}[random.nextInt(3)]));
    }

    /** The fluids: Paper's aquifer against the questions about whole cells, about boxes and about single blocks. */
    @Test
    void fluids() {
        final Random random = new Random(13L + SEED);
        final RandomFunctions functions = new RandomFunctions(lookup, random);
        final Aquifer.Config overworld = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value().aquifers().orElseThrow();
        final int[] kinds = new int[4];
        int known = 0;
        for (int n = 0; n < 500 * TIMES; ++n) {
            final boolean own = n % 3 != 0;
            final RandomState state = state(n, false);
            final Aquifer.Config config = own
                ? new Aquifer.Config(random.nextBoolean() ? overworld.barrierNoise() : functions.tree(2, functions::leaf),
                    random.nextBoolean() ? DensityFunctions.mul(DensityFunctions.constant(2.5F), overworld.fluidLevelFloodednessNoise()) : functions.tree(1, functions::leaf),
                    random.nextInt(6) == 0 ? extreme(random, 2.2E8F) : random.nextBoolean() ? overworld.fluidLevelSpreadNoise() : functions.tree(1, functions::leaf),
                    random.nextBoolean() ? DensityFunctions.mul(DensityFunctions.constant(2.0F), overworld.lavaNoise()) : functions.tree(1, functions::leaf),
                    random.nextBoolean() ? overworld.exclusion() : functions.tree(1, functions::leaf),
                    random.nextInt(8) == 0 ? extreme(random, 2.2E9F) : random.nextBoolean() ? overworld.surfaceLevel() : random.nextBoolean() ? DensityFunctions.constant(random.nextInt(200) - 80)
                        : DensityFunctions.mul(DensityFunctions.constant(100.0F), DensityFunctions.cache(functions.tree(1, () -> functions.known("overworld/continents")))))
                : overworld;
            final int seaLevel = own ? new int[] {63, 63, 0, -60, 200, 32}[random.nextInt(6)] : 63;
            final int minY = own && random.nextInt(3) == 0 ? 16 * (random.nextInt(20) - 12) : -64;
            final int height = 16 * (1 + random.nextInt(24));
            final BlockState sea = own ? new BlockState[] {Blocks.WATER.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.LAVA.defaultBlockState(), Blocks.AIR.defaultBlockState()}[random.nextInt(4)]
                : Blocks.WATER.defaultBlockState();
            final Reader reader = new Reader(state, false);
            final Water.Shared shared;
            final Rows.Layout layout;
            try {
                shared = new Water.Shared(config, reader, state.getOrCreateRandomFactory(Water.randomName()), sea, seaLevel, minY, height, 0, random.nextBoolean());
                final Node level = reader.read(config.surfaceLevel());
                if (level.usesY || !level.same) {
                    continue;
                }
                layout = new Rows.Layout(List.of(level.constant() ? List.of() : List.of(level)));
                shared.levelPlace = level.constant() ? -1 : layout.groups[0].place(level);
                shared.constantLevel = level.constant() ? net.minecraft.util.Mth.floor(level.a) : 0;
            } catch (final Node.Unknown unknown) {
                assertTrue(own, unknown::getMessage);
                continue;
            }
            ++known;
            final Water water = new Water(shared, new Points(new Points.Shared(reader.nodes())));
            final Rows rows = new Rows(layout, 5);
            final Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
            final Aquifer.FluidStatus fluid = new Aquifer.FluidStatus(seaLevel, sea);
            for (int t = 0; t < 2; ++t) {
                final boolean one = random.nextInt(4) == 0;
                final int minX = one ? block(random) : block(random) >> 4 << 4;
                final int minZ = one ? block(random) : block(random) >> 4 << 4;
                final int size = one ? 1 : 16;
                final DensityVolume volume = new DensityVolume(size, height, size, minX, minY, minZ);
                final Aquifer paper = config.create(state.samplersWithContext(SamplerContext.EMPTY_UNCACHED), state.getOrCreateRandomFactory(Identifier.withDefaultNamespace("aquifer")), volume,
                    (x, y, z) -> y < Math.min(-54, seaLevel) ? lava : fluid);
                water.begin(rows, minX, minZ, minX + size - 1, minZ + size - 1);
                final byte[] row = new byte[16];
                for (int i = 0; i < 60; ++i) {
                    // a cell, blocks of it, and the same blocks as single questions
                    final int xz = one ? 1 : 4 << random.nextInt(3);
                    final int cellY = 2 << random.nextInt(4);
                    final int x0 = minX + random.nextInt(size / xz) * xz;
                    final int z0 = minZ + random.nextInt(size / xz) * xz;
                    final int y0 = minY + random.nextInt(height / cellY) * cellY;
                    final boolean whole = !one && y0 <= water.skipAbove() && water.cell(x0, y0, z0, xz, cellY, row);
                    for (int k = 0; k < 24; ++k) {
                        final int x = x0 + random.nextInt(xz);
                        final int y = y0 + random.nextInt(cellY);
                        final int z = z0 + random.nextInt(xz);
                        final float density = k % 4 == 0 ? random.nextFloat() - 0.5F : -random.nextFloat() * (k % 3 == 0 ? 2.0F : 0.2F);
                        final BlockState right = paper.computeSubstance(x, y, z, density);
                        final boolean flows = right != null && paper.shouldScheduleFluidUpdate();
                        final boolean marked = flows && !right.getFluidState().isEmpty();
                        final String at = x + " " + y + " " + z + " " + density + " " + n;
                        if (whole && density <= 0.0F) {
                            assertEquals(right, shared.states[row[y - y0]], at);
                            assertTrue(!marked, at);
                            ++kinds[0];
                        }
                        assertEquals(right, water.computeSubstance(x, y, z, density), at);
                        if (right != null) {
                            assertEquals(flows, water.shouldScheduleFluidUpdate(), at);
                        }
                        if (density <= 0.0F) {
                            final int found = water.fluid(x, y, z, density, false);
                            assertEquals(right, found < 0 ? null : shared.states[found], at);
                            ++kinds[marked ? 1 : right == null ? 2 : 3];
                        }
                    }
                }
                water.end();
            }
        }
        assertTrue(known > 200 && kinds[0] > 10000 && kinds[1] > 1000 && kinds[2] > 1000, known + " " + java.util.Arrays.toString(kinds));
    }

    /** Questions about places without a chunk: heights, columns of blocks and the climate. */
    @Test
    void placesWithoutAChunk() {
        final Random random = new Random(14L + SEED);
        final RandomFunctions functions = new RandomFunctions(lookup, random);
        final BlockState water = Blocks.WATER.defaultBlockState();
        final BlockState lava = Blocks.LAVA.defaultBlockState();
        final int[] found = new int[3];
        for (final var holder : lookup.lookupOrThrow(Registries.NOISE_SETTINGS).listElements().toList()) {
            for (int n = 0; n < 8 * TIMES; ++n) {
                final NoiseGeneratorSettings old = holder.value();
                final NoiseGeneratorSettings settings = n == 0 ? old
                    : new NoiseGeneratorSettings(n < 4 ? old.noiseSettings() : net.minecraft.world.level.levelgen.NoiseSettings.create(-16 * random.nextInt(12), 16 * (2 + random.nextInt(20))), old.defaultBlock(),
                        random.nextBoolean() ? water : lava, n % 2 == 0 ? old.noiseRouter() : new net.minecraft.world.level.levelgen.NoiseRouter(functions.tree(2, functions::leaf), functions.tree(1, functions::leaf),
                            old.noiseRouter().continents(), old.noiseRouter().erosion(), functions.tree(3, functions::leaf), old.noiseRouter().ridges(), old.noiseRouter().chunkSurfaceLevel(), old.noiseRouter().finalDensity()),
                        old.materialRule(), old.spawnTarget(), random.nextInt(200) - 80, old.disableMobGeneration(), old.aquifers(), old.useLegacyRandomSource(), old.debugFunctions());
                final RandomState state = RandomState.create(lookup.lookupOrThrow(Registries.NOISE), n, settings);
                final weft.worldgen.NoiseStep step = weft.worldgen.Steps.of(state).noise();
                if (step == null) {
                    assertTrue(!CompiledNoise.SWITCH.enabled());
                    return;
                }
                final Aquifer.FluidStatus low = new Aquifer.FluidStatus(-54, lava);
                final Aquifer.FluidStatus sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
                final int minY = settings.noiseSettings().minY();
                final int height = settings.noiseSettings().height();
                for (int t = 0; t < 12; ++t) {
                    final int x = block(random);
                    final int z = block(random);
                    final BlockState[] right = new BlockState[height];
                    final DensityVolume volume = new DensityVolume(1, height, 1, x, minY, z);
                    try (net.minecraft.world.level.levelgen.NoiseChunk noise = new net.minecraft.world.level.levelgen.NoiseChunk(state, null, settings, (bx, by, bz) -> by < Math.min(-54, settings.seaLevel()) ? low : sea,
                        net.minecraft.world.level.levelgen.blending.Blender.empty(), volume)) {
                        final DensityBuffer density = DensityBuffer.createUnpooled(height);
                        noise.cachingSamplers().get(settings.noiseRouter().finalDensity()).sampleVolume(density, volume);
                        for (int y = height - 1; y >= 0; --y) {
                            final BlockState fluid = noise.aquifer().computeSubstance(x, minY + y, z, density.get(y));
                            right[y] = fluid == null ? settings.defaultBlock() : fluid;
                        }
                    }
                    final BlockState[] ours = new BlockState[height];
                    final String at = holder.key().identifier() + " " + n + ": " + x + " " + z;
                    if (step.baseColumn(x, z, ours)) {
                        org.junit.jupiter.api.Assertions.assertArrayEquals(right, ours, at);
                        ++found[0];
                    }
                    final List<java.util.function.Predicate<BlockState>> stops = List.of(block -> !block.isAir(), block -> !block.isAir() && block.getFluidState().isEmpty(), block -> block == water, block -> block == lava, BlockState::isAir,
                        block -> false);
                    for (int i = 0; i < stops.size(); ++i) {
                        int top = height - 1;
                        while (top >= 0 && !stops.get(i).test(right[top])) {
                            --top;
                        }
                        final int answer = step.baseHeight(x, z, stops.get(i));
                        if (answer != weft.worldgen.NoiseStep.UNKNOWN) {
                            assertEquals(top < 0 ? weft.worldgen.NoiseStep.NONE : minY + top + 1, answer, at + " question " + i);
                            ++found[1];
                        }
                    }
                    final float[] climate = new float[5 + 7];
                    final int quartY = random.nextInt(40) - 20;
                    if (step.climate(x >> 2, z >> 2, quartY, 7, climate)) {
                        final var router = settings.noiseRouter();
                        final DensitySamplerSet samplers = state.samplersWithContext(SamplerContext.EMPTY_UNCACHED);
                        final DensityFunction[] flat = {router.temperature(), router.vegetation(), router.continents(), router.erosion(), router.ridges()};
                        for (int i = 0; i < climate.length; ++i) {
                            final int k = i;
                            same(samplers.sampleValue(i < 5 ? flat[i] : router.depth(), x >> 2 << 2, i < 5 ? 0 : quartY + i - 5 << 2, z >> 2 << 2), climate[i], () -> at + " climate " + k);
                        }
                        ++found[2];
                    }
                }
            }
        }
        assertTrue((found[0] > 300 && found[1] > 1800 || !CompiledNoise.HEIGHTS.enabled() || !CompiledNoise.WATER.enabled()) && found[2] > 200, java.util.Arrays.toString(found));
    }

    /** Rounding brings the last step of a gradient below the range that it says it has: then Minecraft's minimum of a point is not the one of a volume. */
    @Test
    void minimumOutsideOfTheRange() {
        final RandomState state = state(5L, false);
        final var gradient = new net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction(net.minecraft.core.Direction.Axis.Y,
            net.minecraft.world.level.levelgen.densityfunction.TilingMode.CLAMP_TO_EDGE, 105, 277, 1.828125F, 0.0F);
        // not a constant: for these Minecraft has other classes
        final var zero = new net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction(net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction.Type.MUL,
            new net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction(net.minecraft.core.Direction.Axis.Y, net.minecraft.world.level.levelgen.densityfunction.TilingMode.CLAMP_TO_EDGE, 0, 1, 0.0F, 1.0F),
            new net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction(0.0F));
        final DensityFunction function = new net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction(net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction.Type.MIN, zero, gradient);
        final DensitySamplerSet samplers = state.samplersWithContext(SamplerContext.EMPTY_UNCACHED);
        final DensityVolume volume = new DensityVolume(1, 1, 1, 0, 281, 0);
        final DensityBuffer buffer = DensityBuffer.createUnpooled(1);
        samplers.get(function).sampleVolume(buffer, volume);
        assertTrue(samplers.sampleValue(function, 0, 281, 0) != buffer.get(0), "the case that this test is about");
        final Reader reader = new Reader(state, false);
        final Node node = reader.read(function);
        assertTrue(!node.same);
        final Points points = new Points(new Points.Shared(reader.nodes()));
        points.move(0, 281, 0, true);
        same(samplers.sampleValue(function, 0, 281, 0), points.at(node), () -> "a point");
        points.move(0, 281, 0, false);
        same(buffer.get(0), points.at(node), () -> "a volume");
    }

    /** Points may lie anywhere, also far outside of a world, and what is further away than the limits say may not be left out. */
    @Test
    void distancesToFarPoints() {
        final Random random = new Random(15L + SEED);
        final RandomState state = state(5L, false);
        final DensitySamplerSet samplers = state.samplersWithContext(SamplerContext.EMPTY_UNCACHED);
        final int[] places = {0, 1_000, -30_000_000, 300_000_000, 2_000_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (final DistanceMetric metric : DistanceMetric.values()) {
            for (int n = 0; n < 200 * TIMES; ++n) {
                final DensityFunction distance = DensityFunctions.distanceToPoint(new Vec3i(places[random.nextInt(7)], places[random.nextInt(7)], places[random.nextInt(7)]), metric);
                final int x = block(random);
                final int y = random.nextInt(4064) - 2032;
                final int z = block(random);
                final float value = samplers.sampleValue(distance, x, y, z);
                final DensityFunction near = DensityFunctions.rangeChoice(distance, value * 0.5F, value * 2.0F + 1.0F, DensityFunctions.constant(1.0F), DensityFunctions.constant(-1.0F));
                assertEquals(1.0F, samplers.sampleValue(near, x, y, z));
                final Reader reader = new Reader(state, false);
                final Node node = reader.read(distance);
                final Node choice = reader.read(near);
                assertTrue(node.lo <= value && value <= node.hi, () -> node.lo + " <= " + value + " <= " + node.hi + " " + distance);
                final Points points = new Points(new Points.Shared(reader.nodes()));
                points.move(x, y, z, true);
                same(value, points.at(node), distance::toString);
                same(1.0F, points.at(choice), near::toString);
            }
        }
    }

    /** Numbers so small that they are rounded to a few steps: between corners that are not above 0 there can be blocks above 0. */
    @Test
    void theSmallestNumbers() {
        final Random random = new Random(16L + SEED);
        final int[] cells = new int[3];
        int above = 0;
        for (int n = 0; n < 60 * TIMES; ++n) {
            final int cellY = 4 << n % 3;
            final var noise = lookup.lookupOrThrow(Registries.NOISE).getOrThrow(net.minecraft.world.level.levelgen.Noises.SURFACE);
            final DensityFunction small = DensityFunctions.mul(DensityFunctions.noise(noise, 40.0, 40.0), DensityFunctions.constant(Float.MIN_VALUE * (3 + random.nextInt(30))));
            final DensityFunction function = DensityFunctions.interpolated(n % 2 == 0 ? DensityFunctions.negate(DensityFunctions.abs(small)) : small, 4, cellY);
            final RandomState state = state(n, false);
            final Reader reader = new Reader(state, false);
            final Node node = reader.read(function);
            final Points points = new Points(new Points.Shared(reader.nodes()));
            final List<Node> flats = new ArrayList<>();
            final Program program = new Program(node, 0, 64, 0, flats, points);
            final Rows.Layout layout = new Rows.Layout(List.of(flats));
            program.place(layout);
            final int minX = block(random) >> 4 << 4;
            final int minZ = block(random) >> 4 << 4;
            chunk(random, state, function, program, new Work[] {new Work(program, 0, points, new Edges())}, new Rows(layout, 5), minX, minZ, 0, 64, null, cells);
            final DensityVolume volume = new DensityVolume(16, 64, 16, minX, 0, minZ);
            final DensityBuffer paper = DensityBuffer.createUnpooled(volume.size());
            state.samplersWithContext(SamplerContext.EMPTY_UNCACHED).get(function).sampleVolume(paper, volume);
            for (int i = 0; n % 2 == 0 && i < volume.size(); ++i) {
                above += paper.get(i) > 0.0F ? 1 : 0;
                final float value = paper.get(i);
                assertTrue(node.lo <= value && value <= node.hi, () -> node.lo + " <= " + value + " <= " + node.hi);
            }
        }
        assertTrue(above > 0, "the case that this test is about");
    }

    private static NoiseGeneratorSettings with(final DensityFunction density, final Aquifer.Config fluids) {
        final NoiseGeneratorSettings old = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        final var router = old.noiseRouter();
        return new NoiseGeneratorSettings(old.noiseSettings(), old.defaultBlock(), old.defaultFluid(), new net.minecraft.world.level.levelgen.NoiseRouter(router.temperature(), router.vegetation(), router.continents(),
            router.erosion(), router.depth(), router.ridges(), router.chunkSurfaceLevel(), density), old.materialRule(), old.spawnTarget(), old.seaLevel(), old.disableMobGeneration(), Optional.of(fluids),
            old.useLegacyRandomSource(), old.debugFunctions());
    }

    /**
     * What a cache holds after the density was computed for a chunk is what the fluids get when they ask for a block of it, and for some functions that is not what they would get without the
     * cache. Such worlds are left to Minecraft, but only these.
     */
    @Test
    void cachesOfTheDensityThatTheFluidsAsk() {
        org.junit.jupiter.api.Assumptions.assumeTrue(CompiledNoise.SWITCH.enabled());
        final Aquifer.Config old = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value().aquifers().orElseThrow();
        final var noise = lookup.lookupOrThrow(Registries.NOISE).getOrThrow(net.minecraft.world.level.levelgen.Noises.AQUIFER_BARRIER);
        final double[] scales = {1.1e9, 1.0};
        for (int i = 0; i < 2; ++i) {
            final DensityFunction cached = DensityFunctions.cache(DensityFunctions.noise(noise, scales[i], scales[i]));
            final DensityFunction density = DensityFunctions.interpolated(DensityFunctions.add(cached, DensityFunctions.yClampedGradient(0, 100, 1.0F, -1.0F)), 4, 8);
            final Aquifer.Config both = new Aquifer.Config(DensityFunctions.mul(cached, DensityFunctions.constant(0.5F)), old.fluidLevelFloodednessNoise(), old.fluidLevelSpreadNoise(), old.lavaNoise(), old.exclusion(),
                old.surfaceLevel());
            final RandomState state = RandomState.create(lookup.lookupOrThrow(Registries.NOISE), 7L, with(density, both));
            final DensitySamplerSet samplers = state.samplersWithContext(SamplerContext.builder().enableCaches().build());
            final DensityVolume volume = new DensityVolume(16, 64, 16, 1600, 0, 1600);
            samplers.get(density).sampleVolume(DensityBuffer.createUnpooled(volume.size()), volume);
            int different = 0;
            for (int k = 0; k < 128; ++k) {
                final int x = 1600 + (k & 3) * 4;
                final int y = (k >> 4) * 8;
                final int z = 1600 + (k >> 2 & 3) * 4;
                different += samplers.sampleValue(both.barrierNoise(), x, y, z) == state.samplersWithContext(SamplerContext.EMPTY_UNCACHED).sampleValue(both.barrierNoise(), x, y, z) ? 0 : 1;
            }
            assertEquals(i == 0, different > 0, different + " different, the case that this test is about");
            assertEquals(i == 0, weft.worldgen.Steps.of(state).noise() == null, "scale " + scales[i]);
        }
        // the same cache, but nobody fills it with a volume
        final Aquifer.Config alone = new Aquifer.Config(DensityFunctions.cache(DensityFunctions.noise(noise, 1.3, 1.3)), old.fluidLevelFloodednessNoise(), old.fluidLevelSpreadNoise(), old.lavaNoise(), old.exclusion(),
            old.surfaceLevel());
        final DensityFunction density = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value().noiseRouter().finalDensity();
        assertTrue(weft.worldgen.Steps.of(RandomState.create(lookup.lookupOrThrow(Registries.NOISE), 7L, with(density, alone))).noise() != null);
    }
}
