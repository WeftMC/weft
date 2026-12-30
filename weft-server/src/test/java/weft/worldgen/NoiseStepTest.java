package weft.worldgen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.serialization.Lifecycle;
import io.papermc.paper.configuration.GlobalConfiguration;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Every kind of world that the game has: a step is found for it, and makes the same chunks as Paper's way. */
class NoiseStepTest {

    private static HolderLookup.Provider registries;

    @BeforeAll
    static void bootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registries = VanillaRegistries.createLookup();
        fixFarEnd(true);
    }

    /** The islands of the end ask Paper's configuration. */
    private static void fixFarEnd(final boolean fix) throws ReflectiveOperationException {
        if (GlobalConfiguration.get() == null) {
            final Field instance = GlobalConfiguration.class.getDeclaredField("instance");
            instance.setAccessible(true);
            instance.set(null, new GlobalConfiguration());
        }
        final GlobalConfiguration configuration = GlobalConfiguration.get();
        if (configuration.misc == null) {
            configuration.misc = configuration.new Misc();
        }
        configuration.misc.fixFarEndTerrainGeneration = fix;
    }

    static List<ResourceKey<NoiseGeneratorSettings>> worlds() {
        return List.of(
            NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES, NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.NETHER,
            NoiseGeneratorSettings.END, NoiseGeneratorSettings.CAVES, NoiseGeneratorSettings.FLOATING_ISLANDS
        );
    }

    @ParameterizedTest
    @MethodSource("worlds")
    void sameChunks(final ResourceKey<NoiseGeneratorSettings> world) throws ReflectiveOperationException {
        sameChunks(world, pos -> Beardifier.EMPTY);
    }

    /** Beyond 370,000 blocks a square does not fit into an int any more. */
    @Test
    void endWithoutPapersFix() throws ReflectiveOperationException {
        fixFarEnd(false);
        try {
            sameChunks(NoiseGeneratorSettings.END, pos -> Beardifier.EMPTY);
        } finally {
            fixFarEnd(true);
        }
    }

    /** The ground is raised, cut away or closed round their pieces, in all ways that the game has. */
    @ParameterizedTest
    @MethodSource("worlds")
    void sameChunksWithStructures(final ResourceKey<NoiseGeneratorSettings> world) throws ReflectiveOperationException {
        sameChunks(world, pos -> {
            final Random random = new Random(pos.toLong());
            final List<Beardifier.Rigid> pieces = new ArrayList<>();
            final List<JigsawJunction> junctions = new ArrayList<>();
            BoundingBox all = null;
            for (int i = 0; i < 12; ++i) {
                final int x = pos.getMinBlockX() + random.nextInt(48) - 24, z = pos.getMinBlockZ() + random.nextInt(48) - 24, y = random.nextInt(-40, 120);
                final BoundingBox box = new BoundingBox(x, y, z, x + random.nextInt(12), y + random.nextInt(12), z + random.nextInt(12));
                pieces.add(new Beardifier.Rigid(box, TerrainAdjustment.values()[i % TerrainAdjustment.values().length], random.nextInt(3)));
                final JigsawJunction junction = new JigsawJunction(x + 5, y + 2, z - 4, 0, StructureTemplatePool.Projection.RIGID);
                junctions.add(junction);
                final BoundingBox both = BoundingBox.encapsulating(box, new BoundingBox(new BlockPos(x + 5, y + 2, z - 4)));
                all = all == null ? both : BoundingBox.encapsulating(all, both);
            }
            return new Beardifier(pieces, junctions, all.inflatedBy(24));
        });
    }

    @SuppressWarnings("unchecked")
    private static void sameChunks(final ResourceKey<NoiseGeneratorSettings> world, final Function<ChunkPos, Beardifier> structures) throws ReflectiveOperationException {
        org.junit.jupiter.api.Assumptions.assumeTrue(weft.worldgen.compile.CompiledStep.SWITCH.on()); // else there is no step of its own to compare
        final Holder<NoiseGeneratorSettings> holder = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(world);
        final NoiseGeneratorSettings settings = holder.value();
        final RandomState mine = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), 42L);
        final RandomState plain = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), 42L);
        plain.weft$noiseStep = new NoiseSteps.Choice(settings, null);
        final NoiseStep step = NoiseSteps.of(settings, mine);
        assertNotNull(step, "no step for this world");

        final Holder<Biome> plains = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        final MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Registry.register(biomes, Biomes.PLAINS, plains.value());
        biomes.freeze();
        final PalettedContainerFactory containers = PalettedContainerFactory.create(new RegistryAccess.ImmutableRegistryAccess(List.of(biomes)));
        final NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(plains), holder);
        final Field fluids = NoiseBasedChunkGenerator.class.getDeclaredField("globalFluidPicker");
        fluids.setAccessible(true);
        final Aquifer.FluidPicker picker = ((Supplier<Aquifer.FluidPicker>) fluids.get(generator)).get();
        final NoiseSettings noise = settings.noiseSettings();
        final LevelHeightAccessor height = LevelHeightAccessor.create(Math.min(noise.minY(), 0), 384);

        for (final ChunkPos pos : new ChunkPos[] {new ChunkPos(0, 0), new ChunkPos(-1, 0), new ChunkPos(400, -300), new ChunkPos(-26000, 31000), new ChunkPos(1873740, -1873745)}) {
            final ProtoChunk theirs = new ProtoChunk(pos, UpgradeData.EMPTY, height, containers, null);
            theirs.getOrCreateNoiseChunk(chunk -> NoiseChunk.forChunk(chunk, plain, structures.apply(pos), settings, picker, Blender.empty()));
            generator.fillFromNoise(Blender.empty(), plain, null, theirs).join();

            final ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, containers, null);
            for (final LevelChunkSection section : chunk.getSections()) {
                section.acquire();
            }
            assertNotNull(step.fill(chunk, structures.apply(pos)), "the step gave up");
            for (final LevelChunkSection section : chunk.getSections()) {
                section.release();
            }
            compare(theirs, chunk);
        }
    }

    private static void compare(final ChunkAccess theirs, final ChunkAccess mine) {
        for (int i = 0; i < theirs.getSections().length; ++i) {
            for (int j = 0; j < 4096; ++j) {
                final BlockState expected = theirs.getSection(i).getBlockState(j & 15, j >> 8, j >> 4 & 15);
                final BlockState actual = mine.getSection(i).getBlockState(j & 15, j >> 8, j >> 4 & 15);
                if (expected != actual) {
                    assertSame(expected, actual, mine.getPos() + " section " + i + " block " + (j & 15) + " " + (j >> 8) + " " + (j >> 4 & 15));
                }
            }
            assertEquals(theirs.getSection(i).hasOnlyAir(), mine.getSection(i).hasOnlyAir());
            assertEquals(theirs.getPostProcessing()[i], mine.getPostProcessing()[i], "marks for fluids");
        }
        for (final Heightmap.Types type : new Heightmap.Types[] {Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG}) {
            assertArrayEquals(theirs.getOrCreateHeightmapUnprimed(type).getRawData(), mine.getOrCreateHeightmapUnprimed(type).getRawData());
        }
    }
}
