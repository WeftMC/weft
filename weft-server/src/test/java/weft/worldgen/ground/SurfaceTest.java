package weft.worldgen.ground;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.condition.AbovePreliminarySurfaceCondition;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.HoleCondition;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.condition.NoiseThresholdCondition;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import net.minecraft.world.level.levelgen.material.condition.SteepCondition;
import net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition;
import net.minecraft.world.level.levelgen.material.condition.TemperatureCondition;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import net.minecraft.world.level.levelgen.material.condition.WaterCondition;
import net.minecraft.world.level.levelgen.material.condition.YCondition;
import net.minecraft.world.level.levelgen.material.rule.BandlandsRule;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.levelgen.placement.CaveSurface;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.ticks.ProtoChunkTicks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import weft.worldgen.Terrain;

/** The terrain of random worlds, against {@code ChunkTerrainBuilder} of the game: random rules on random ground with caves, carvers and fluids; blocks, heights and marks. */
class SurfaceTest {

    private static HolderLookup.Provider registries;
    private static HolderGetter<NormalNoise> noises;

    private static final List<ResourceKey<Biome>> BIOMES = List.of(Biomes.PLAINS, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN, Biomes.SNOWY_SLOPES,
        Biomes.DESERT, Biomes.LUSH_CAVES, Biomes.TAIGA);
    private static final List<ResourceKey<Biome>> MORE_BIOMES = List.of(Biomes.FOREST, Biomes.JUNGLE, Biomes.SAVANNA, Biomes.SWAMP, Biomes.BEACH, Biomes.RIVER, Biomes.GROVE, Biomes.MEADOW, Biomes.DARK_FOREST);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registries = VanillaRegistries.createWorldLookup();
        noises = registries.lookupOrThrow(Registries.NOISE);
    }

    private static Holder<Biome> biome(final ResourceKey<Biome> key) {
        return registries.lookupOrThrow(Registries.BIOME).getOrThrow(key);
    }

    /** Random things for one world. Wild: numbers that no pack would have. */
    private record Made(Random random, int minY, int height, boolean wild) {

        private static final Block[] GROUND = {Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.ICE, Blocks.SHORT_GRASS, Blocks.OAK_FENCE, Blocks.CACTUS};
        private static final Block[] RESULTS = {Blocks.STONE, Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.WATER, Blocks.LAVA, Blocks.AIR, Blocks.CAVE_AIR, Blocks.POWDER_SNOW, Blocks.MAGMA_BLOCK, Blocks.SAND, Blocks.ICE,
            Blocks.GRANITE, Blocks.KELP, Blocks.TERRACOTTA};

        private int number(final int from, final int to) {
            if (this.wild && this.random.nextInt(5) == 0) {
                return new int[] {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE - 5, Integer.MIN_VALUE + 5, 1 << 30, -1 << 30, 10_000, -10_000}[this.random.nextInt(8)];
            }
            return from + this.random.nextInt(to - from + 1);
        }

        private VerticalAnchor anchor() {
            return switch (this.random.nextInt(3)) {
                case 0 -> VerticalAnchor.absolute(this.minY - 8 + this.random.nextInt(this.height + 16));
                case 1 -> VerticalAnchor.aboveBottom(this.random.nextInt(this.height + 8));
                default -> VerticalAnchor.belowTop(this.random.nextInt(this.height + 8));
            };
        }

        private DensityFunction function(final int depth) {
            return switch (this.random.nextInt(depth <= 0 ? 3 : 8)) {
                case 0 -> DensityFunctions.constant(this.random.nextInt(3) == 0 ? 0.0F : this.random.nextFloat() * 2.0F - 1.0F);
                case 1 -> DensityFunctions.noise(noises.getOrThrow(this.random.nextBoolean() ? Noises.ORE_VEININESS : Noises.ORE_GAP), this.random.nextInt(3), this.random.nextInt(4));
                case 2 -> {
                    final int from = this.minY + this.random.nextInt(this.height);
                    yield DensityFunctions.yClampedGradient(from, from + 1 + this.random.nextInt(60), this.random.nextFloat() * 2.0F - 1.0F, this.random.nextFloat() * 2.0F - 1.0F);
                }
                case 3 -> DensityFunctions.linearUpscale(this.function(depth - 1), 4, 4 << this.random.nextInt(2));
                case 4 -> DensityFunctions.add(this.function(depth - 1), this.function(depth - 1));
                case 5, 6 -> {
                    final int from = this.minY - 10 + this.random.nextInt(this.height);
                    yield DensityFunctions.rangeChoice(DensityFunctions.yClampedGradient(-4064, 4062, -4064.0F, 4062.0F), from, from + this.random.nextInt(60), this.function(depth - 1),
                        this.random.nextInt(4) == 0 ? this.function(depth - 1) : DensityFunctions.constant(this.random.nextBoolean() ? -1.0F : 0.0F));
                }
                default -> this.random.nextInt(4) == 0 ? DensityFunctions.cache(this.function(depth - 1)) : DensityFunctions.abs(this.function(depth - 1));
            };
        }

        private MaterialCondition condition() {
            return switch (this.random.nextInt(16)) {
                case 0, 1 -> {
                    final List<Holder<Biome>> biomes = new ArrayList<>();
                    for (int i = this.random.nextInt(4); i >= 0; --i) {
                        biomes.add(biome(BIOMES.get(this.random.nextInt(BIOMES.size()))));
                    }
                    yield new BiomeCondition(HolderSet.direct(biomes));
                }
                case 2 -> AbovePreliminarySurfaceCondition.INSTANCE;
                case 3 -> SteepCondition.INSTANCE;
                case 4 -> HoleCondition.INSTANCE;
                case 5 -> TemperatureCondition.INSTANCE;
                case 6 -> new VerticalGradientCondition(Identifier.withDefaultNamespace("test" + this.random.nextInt(3)), this.anchor(), this.anchor());
                case 7, 8 -> new StoneDepthCondition(this.number(-3, 5), this.random.nextBoolean(), this.random.nextBoolean() ? 0 : this.number(-5, 30), this.random.nextInt(3) == 0 ? CaveSurface.CEILING : CaveSurface.FLOOR);
                case 9, 10 -> new WaterCondition(this.number(-5, 3), this.number(-3, 3), this.random.nextBoolean());
                case 11, 12 -> new YCondition(this.anchor(), this.number(-3, 3), this.random.nextBoolean());
                case 13 -> {
                    final double from = this.random.nextInt(4) == 0 ? -Double.MAX_VALUE : this.random.nextDouble() - 0.7;
                    yield new NoiseThresholdCondition(this.random.nextBoolean() ? Noises.SURFACE : Noises.ORE_GAP, from, this.random.nextInt(3) == 0 ? Double.MAX_VALUE : from + this.random.nextDouble() * 0.5, this.random.nextBoolean());
                }
                default -> this.random.nextInt(4) == 0 ? new MaterialCondition.HolderHolder(Holder.direct(this.condition())) : new NotCondition(this.condition());
            };
        }

        private MaterialRule rule(final int depth) {
            final int kind = depth <= 0 ? 0 : this.random.nextInt(12);
            if (kind < 2) {
                return new BlockRule(RESULTS[this.random.nextInt(this.random.nextBoolean() ? 3 : RESULTS.length)].defaultBlockState());
            }
            if (kind < 5) {
                final List<MaterialRule> rules = new ArrayList<>();
                for (int i = this.random.nextInt(4); i >= 0; --i) {
                    rules.add(this.rule(depth - 1));
                }
                return new SequenceRule(rules);
            }
            if (kind == 5 && this.random.nextInt(3) == 0) {
                return BandlandsRule.INSTANCE;
            }
            if (kind == 6 && this.random.nextInt(3) == 0) {
                return new OreVeinRule(Blocks.GOLD_ORE.defaultBlockState(), Blocks.RAW_GOLD_BLOCK.defaultBlockState(), Blocks.GRANITE.defaultBlockState(), this.random.nextFloat(), this.function(3), this.function(1),
                    this.random.nextInt(8) == 0 ? this.function(2) : DensityFunctions.noise(noises.getOrThrow(Noises.ORE_GAP)));
            }
            if (kind == 7 && this.random.nextInt(3) == 0) {
                return new MaterialRule.HolderHolder(Holder.direct(this.rule(depth - 1)));
            }
            return new ConditionRule(this.condition(), this.rule(depth - 1));
        }

        /** The shape of the ground: full, hills with caves, single blocks in the air, or nothing. */
        private DensityFunction density() {
            final int from = this.minY - 20 + this.random.nextInt(this.height + 20);
            final DensityFunction gradient = DensityFunctions.yClampedGradient(from, from + 1 + this.random.nextInt(100), 1.0F, -1.0F);
            final double scale = this.random.nextInt(3) == 0 ? 40.0 : 1.0 + this.random.nextInt(8);
            final DensityFunction rough = DensityFunctions.add(gradient, DensityFunctions.mul(DensityFunctions.constant(0.5F + this.random.nextFloat() * 3.0F),
                DensityFunctions.noise(noises.getOrThrow(this.random.nextBoolean() ? Noises.ORE_GAP : Noises.SURFACE), scale, scale)));
            return switch (this.random.nextInt(8)) {
                case 0 -> DensityFunctions.constant(1.0F);
                case 1 -> this.random.nextInt(4) == 0 ? DensityFunctions.constant(-1.0F) : gradient;
                case 2, 3 -> rough;
                default -> DensityFunctions.linearUpscale(rough, 4, 4 << this.random.nextInt(2));
            };
        }
    }

    private static net.minecraft.core.IdMapper<Holder<Biome>> numbers() {
        final net.minecraft.core.IdMapper<Holder<Biome>> numbers = new net.minecraft.core.IdMapper<>();
        BIOMES.forEach(key -> numbers.add(biome(key)));
        MORE_BIOMES.forEach(key -> numbers.add(biome(key)));
        return numbers;
    }

    private static ProtoChunk chunk(final ChunkPos pos, final LevelHeightAccessor heights) {
        final LevelChunkSection[] sections = new LevelChunkSection[heights.getSectionsCount()];
        for (int i = 0; i < sections.length; ++i) {
            sections[i] = new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY), null),
                new PalettedContainer<>(biome(Biomes.PLAINS), Strategy.createForBiomes(numbers()), null));
        }
        return new ProtoChunk(pos, UpgradeData.EMPTY, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), heights, null, null);
    }

    private static void same(final ProtoChunk right, final ProtoChunk ours, final String what) {
        for (int i = 0; i < right.getSectionsCount(); ++i) {
            for (int j = 0; j < 4096; ++j) {
                if (right.getSection(i).getStates().get(j) != ours.getSection(i).getStates().get(j)) {
                    throw new AssertionError((j & 15) + " " + (right.getMinY() + i * 16 + (j >> 8)) + " " + (j >> 4 & 15) + " in chunk " + right.getPos() + ": " + right.getSection(i).getStates().get(j) + ", but here "
                        + ours.getSection(i).getStates().get(j) + ", " + what);
                }
            }
            assertTrue(right.getSection(i).weft$sameCounts(ours.getSection(i)), "counts of section " + i);
            assertEquals(right.getPostProcessing()[i], ours.getPostProcessing()[i], what);
        }
        for (final Heightmap.Types type : new Heightmap.Types[] {Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG}) {
            assertArrayEquals(right.getOrCreateHeightmapUnprimed(type).getRawData(), ours.getOrCreateHeightmapUnprimed(type).getRawData(), what);
        }
    }

    private static int[] compare(final int rounds, final long start, final boolean wild) {
        final Random random = new Random(start + Long.getLong("weft.test.seed", 0L));
        final NoiseGeneratorSettings overworld = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        final int[] ways = new int[5];
        for (int n = 0; n < rounds; ++n) {
            final int minY = -64 + 16 * random.nextInt(5);
            final int height = 16 * (1 + random.nextInt(8));
            final Made made = new Made(random, minY, height, wild);
            final MaterialRule rule = made.rule(6);
            final NoiseRouter old = overworld.noiseRouter();
            final DensityFunction level = switch (random.nextInt(4)) {
                case 0 -> DensityFunctions.constant(minY + random.nextInt(height));
                case 1 -> DensityFunctions.constant(random.nextBoolean() ? 1.0e6F : -1.0e6F);
                default -> DensityFunctions.add(DensityFunctions.constant(minY + random.nextInt(height)), DensityFunctions.mul(DensityFunctions.constant(20.0F), DensityFunctions.noise(noises.getOrThrow(Noises.SURFACE), 1.0, 0.0)));
            };
            final NoiseRouter router = new NoiseRouter(old.temperature(), old.vegetation(), old.continents(), old.erosion(), old.depth(), old.ridges(), level, made.density());
            final NoiseGeneratorSettings settings = new NoiseGeneratorSettings(NoiseSettings.create(minY, height), Blocks.WATER.defaultBlockState(), router, Holder.direct(rule),
                List.of(), minY + random.nextInt(height), false, random.nextBoolean() ? overworld.aquifers() : Optional.empty(), random.nextInt(4) == 0, NoiseGeneratorSettings.DebugFunctions.EMPTY);
            final RandomState state = RandomState.createForTesting(noises, random.nextLong(), settings);
            // the world can be higher than the noise
            final LevelHeightAccessor heights = random.nextInt(3) == 0 ? LevelHeightAccessor.create(minY - 16 * random.nextInt(2), height + 16 * (1 + random.nextInt(3))) : LevelHeightAccessor.create(minY, height);
            final int range = new int[] {10, 3000, 1_874_990}[random.nextInt(3)];
            final ChunkPos pos = new ChunkPos(random.nextInt(2 * range) - range, random.nextInt(2 * range) - range);
            final List<Holder<Biome>> inside = new ArrayList<>();
            for (int i = random.nextInt(4); i >= 0; --i) {
                inside.add(biome(BIOMES.get(random.nextInt(BIOMES.size()))));
            }
            if (n % 8 == 0) { // many in one chunk
                MORE_BIOMES.subList(0, random.nextInt(MORE_BIOMES.size() + 1)).forEach(key -> inside.add(biome(key)));
                BIOMES.forEach(key -> inside.add(biome(key)));
            }
            final int size = random.nextInt(4); // of the pieces with one biome
            final long pieces = random.nextLong();
            final NoiseBiomeResolver noiseBiomes = (x, y, z) -> inside.get(Math.floorMod(new Random(pieces + (x >> size) * 31L + (y >> size) * 1_000_003L + (z >> size) * 1_000_000_007L).nextInt(), inside.size()));
            final long zoom = random.nextLong();
            final Set<Holder<Biome>> possible = random.nextInt(6) == 0 ? null : new HashSet<>(inside);
            if (possible != null) {
                for (int i = random.nextInt(3); i > 0; --i) {
                    possible.add(biome(BIOMES.get(random.nextInt(BIOMES.size()))));
                }
                final Holder<Biome> first = inside.getFirst();
                if (possible.size() > 1 && random.nextInt(8) == 0 && !first.is(Biomes.ERODED_BADLANDS) && !first.is(Biomes.FROZEN_OCEAN) && !first.is(Biomes.DEEP_FROZEN_OCEAN)) {
                    possible.remove(first); // a biome that nobody announced: cannot be, all chunks around are asked, but the rules know an answer
                }
            }
            final NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(inside.getFirst()), Holder.direct(settings));
            final ProtoChunk right = chunk(pos, heights);
            final ProtoChunk ours = chunk(pos, heights);
            for (final ProtoChunk chunk : new ProtoChunk[] {right, ours}) {
                final BiomeResolver stored = new CachedChunkBiomeResolver(chunk, noiseBiomes, zoom);
                for (int i = 0; i < chunk.getSectionsCount(); ++i) {
                    chunk.getSection(i).fillBiome(stored, pos.getMinBlockX(), chunk.getMinY() + i * 16, pos.getMinBlockZ());
                }
                chunk.setPersistedStatus(ChunkStatus.BIOMES);
            }
            final DensityVolume volume = new DensityVolume(16, height, 16, pos.getMinBlockX(), minY, pos.getMinBlockZ());
            final Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
            final Aquifer.FluidStatus water = new Aquifer.FluidStatus(settings.seaLevel(), Blocks.WATER.defaultBlockState());
            final Aquifer.FluidPicker fluids = (x, y, z) -> y < Math.min(-54, settings.seaLevel()) ? lava : water;
            final String what = "round " + n + ", possible " + possible + ", rules " + rule;
            try (NoiseChunk noise = new NoiseChunk(state, volume, ContextMap.EMPTY, router.finalDensity(), settings.aquifers().orElse(null), fluids);
                NoiseChunk second = new NoiseChunk(state, volume, ContextMap.EMPTY, router.finalDensity(), settings.aquifers().orElse(null), fluids)) {
                try (Terrain terrain = Terrain.of(settings, state, ours, second, Blender.empty())) {
                    if (!terrain.build(generator, null, null, noiseBiomes, possible, new Terrain.Wish(null, true, true, true))) {
                        ++ways[1];
                        continue;
                    }
                }
                ++ways[0];
                noise.weft$compute();
                final CarvingMask mask = generator.weft$carvingMask(right, Blender.empty(), state, null, noiseBiomes);
                new ChunkTerrainBuilder(state, noise.cachingSamplers(), noise.volumeWithBlocks(), rule, right, possible, null).weft$fillChunk(right, noise, mask, null, null, true, true);
                same(right, ours, what);
                for (final LevelChunkSection section : right.getSections()) {
                    ways[2] += section.hasOnlyAir() ? 0 : 1;
                }
                for (final it.unimi.dsi.fastutil.shorts.ShortList marks : right.getPostProcessing()) {
                    ways[3] += marks == null ? 0 : marks.size();
                }
                ways[4] += mask == null ? 0 : 1;
            }
        }
        System.out.println(ways[0] + " chunks here, " + ways[1] + " by the game, " + ways[2] + " sections with blocks, " + ways[3] + " marks, " + ways[4] + " chunks with carvers");
        return ways;
    }

    @Test
    void theSameSurface() {
        org.junit.jupiter.api.Assumptions.assumeTrue(CompiledGround.SURFACE.enabled()); // without it the game does all of them
        final int[] ways = compare(1500, 21L, false);
        assertTrue(ways[0] > 1200 && ways[2] > 3_000 && ways[3] > 1_000 && ways[4] > 500, java.util.Arrays.toString(ways));
    }

    @Test
    void theSameSurfaceWithNumbersThatNobodyWouldUse() {
        org.junit.jupiter.api.Assumptions.assumeTrue(CompiledGround.SURFACE.enabled()); // without it the game does all of them
        final int[] ways = compare(1000, 22L, true);
        assertTrue(ways[0] > 800, ways[0] + " here, " + ways[1] + " by the game");
    }
}
