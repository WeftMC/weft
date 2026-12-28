package weft.worldgen;

import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * One chunk on its way through {@code NoiseBasedChunkGenerator.buildTerrain}: the noise fills {@link #cells()}, the surface and the carvers change them, {@link #write()} gives the
 * sections to the chunk. A step that says no is done by Paper's code on the chunk, which gets everything before that, and the step after it reads the chunk again. The same around the
 * calls of a generator of a plugin.
 */
public final class Terrain implements AutoCloseable {

    /** A check of what is here, without any step: after each step of Paper all blocks are read and written again. */
    static final boolean REWRITE = Boolean.getBoolean("weft.gen.rewrite");

    public final Steps steps;
    public final ChunkAccess chunk;
    /** Paper's object for this chunk. What it computes is computed when it is asked for. */
    public final NoiseChunk noiseChunk;
    public final Blender blender;
    private @Nullable Cells cells;
    private boolean read; // the cells are the blocks of the chunk, or newer
    private boolean written = true; // the chunk has the blocks of the cells
    private NoiseStep.@Nullable InChunk noise;

    private Terrain(final Steps steps, final ChunkAccess chunk, final NoiseChunk noiseChunk, final Blender blender) {
        this.steps = steps;
        this.chunk = chunk;
        this.noiseChunk = noiseChunk;
        this.blender = blender;
    }

    /** Null: Paper's way for the whole chunk. So for chunks that only get what is below 0, for the debug options, and for the other side of a check. */
    public static @Nullable Terrain of(final NoiseGeneratorSettings settings, final RandomState random, final ChunkAccess chunk, final NoiseChunk noiseChunk, final Blender blender) {
        if (!(chunk instanceof final ProtoChunk proto) || chunk instanceof TerrainCheck.Twin || proto.isUpgrading() || SharedConstants.DEBUG_AQUIFERS || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION
            || SharedConstants.DEBUG_DISABLE_ORE_VEINS || SharedConstants.DEBUG_ORE_VEINS || SharedConstants.DEBUG_DISABLE_SURFACE || SharedConstants.DEBUG_DISABLE_CARVERS) {
            return null;
        }
        final Steps steps = Steps.of(settings, random);
        if (steps == null || steps.noise() == null && steps.ground() == null && !REWRITE) {
            return null;
        }
        final NoiseSettings noise = settings.noiseSettings();
        if (chunk.getMinY() > noise.minY() || chunk.getMinY() + chunk.getHeight() < noise.minY() + noise.height()) {
            return null; // the noise is cut off at the ends of the world
        }
        for (final LevelChunkSection section : chunk.getSections()) {
            if (section.getStates().getClass() != PalettedContainer.class) {
                return null; // of a plugin
            }
        }
        return new Terrain(steps, chunk, noiseChunk, blender);
    }

    /** The structures that shape the ground here. Null: none. */
    public @Nullable Beards beards() {
        final Beardifier beard = this.noiseChunk.weft$beard;
        return beard == null ? null : Beards.of(beard);
    }

    /** The blocks as they are now. Null if they do not fit in: then the step has to say no. */
    public @Nullable Cells cells() {
        if (this.cells == null) {
            this.cells = Cells.take(this.chunk, this.steps.states);
        }
        if (!this.read) {
            if (!this.cells.read()) {
                return null;
            }
            this.read = true;
        }
        this.written = false;
        return this.cells;
    }

    /** The answers of the noise of this chunk, from Weft's noise or from Paper's. */
    public NoiseStep.InChunk noise() {
        if (this.noise == null) {
            final NoiseStep step = this.steps.noise();
            final NoiseStep.InChunk own = step != null ? step.inChunk(this) : null;
            this.noise = own != null ? own : new Asked(this.noiseChunk, this.steps.settings);
        }
        return this.noise;
    }

    /** Instead of doFill. False: Paper has to do it. */
    public boolean fill() {
        final NoiseStep step = this.steps.noise();
        if (step == null) {
            return false;
        }
        for (final LevelChunkSection section : this.chunk.getSections()) {
            if (!section.hasOnlyAir()) {
                return false;
            }
        }
        if (this.cells == null) {
            this.cells = Cells.take(this.chunk, this.steps.states);
        }
        this.noise = step.fill(this);
        this.read = this.noise != null;
        this.written = this.noise == null;
        return this.read;
    }

    /** For {@link NoiseStep#fill} only: the cells before anything is in them. */
    public Cells empty() {
        return java.util.Objects.requireNonNull(this.cells);
    }

    /** Instead of buildSurface. False: Paper has to do it, and the chunk has all blocks. */
    public boolean surface(final WorldGenerationContext context, final BiomeManager biomes, final Set<Holder<Biome>> possibleBiomes) {
        final GroundStep step = this.steps.ground();
        return step != null && step.surface(this, context, biomes, possibleBiomes) || this.paper();
    }

    /** Instead of generateCarvers. False: Paper has to do it, and the chunk has all blocks. */
    public boolean carve(final WorldGenerationContext context, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final BiomeResolver uncached, final BiomeManager biomes) {
        final GroundStep step = this.steps.ground();
        return step != null && step.carve(this, context, generator, region, uncached, biomes) || this.paper();
    }

    private boolean paper() {
        this.write();
        return false;
    }

    /** Gives the blocks to the chunk, before somebody else looks at it. He may change them. */
    public void write() {
        if (!this.written && this.cells != null) {
            this.cells.write();
        } else if (REWRITE) {
            final Cells cells = this.cells();
            weft.Verify.check("gen.rewrite", cells != null, () -> "too many states");
            if (cells != null) {
                cells.touchAll();
                cells.write();
            }
        }
        this.written = true;
        this.read = false;
    }

    /** After the carvers. */
    @Override
    public void close() {
        this.write();
        if (this.noise != null) {
            this.noise.done();
        }
        if (this.cells != null) {
            this.cells.give();
            this.cells = null;
        }
    }

    /** Paper's answers. */
    private static final class Asked implements NoiseStep.InChunk {

        private final NoiseChunk noise;
        private final NoiseGeneratorSettings settings;
        private @Nullable DensityBuffer levels;

        Asked(final NoiseChunk noise, final NoiseGeneratorSettings settings) {
            this.noise = noise;
            this.settings = settings;
        }

        @Override
        public int surfaceLevel(final int x, final int z) {
            if (this.levels == null) { // as MaterialRuleContext.getMinSurfaceLevel
                final DensityVolume all = this.noise.volume();
                final DensityVolume volume = new DensityVolume(all.sizeX(), 1, all.sizeZ(), all.minBlockX(), 0, all.minBlockZ());
                this.levels = DensityBuffer.createUnpooled(volume.size());
                this.noise.cachingSamplers().get(this.settings.noiseRouter().chunkSurfaceLevel()).sampleVolume(this.levels, volume);
            }
            return Mth.floor(this.levels.get(z << 4 | x));
        }

        @Override
        public Aquifer aquifer() {
            return this.noise.aquifer();
        }

        @Override
        public BlockValues values(final DensityFunction function) {
            final DensityVolume volume = this.noise.volume();
            final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
            this.noise.cachingSamplers().get(function).sampleVolume(buffer, volume);
            return new BlockValues() {
                @Override
                public boolean some(final int x, final int z, final int fromY, final int toY) {
                    return true;
                }

                @Override
                public float at(final int x, final int y, final int z) {
                    return buffer.get(volume.indexUnchecked(x, y - volume.minBlockY(), z));
                }
            };
        }
    }
}
