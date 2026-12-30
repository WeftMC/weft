package weft.worldgen;

import java.util.Objects;
import java.util.Set;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import org.jspecify.annotations.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * One chunk on its way through {@code NoiseBasedChunkGenerator.buildTerrain}: the noise fills {@link Cells} with solid ground, fluids and air ({@link NoiseStep}), the ground turns the solid
 * into blocks and leaves out what is carved ({@link GroundStep}), then the chunk gets its sections. If only one of the two knows the world, Paper's code does the other half: its columns come
 * from here, or the columns here from it. A generator of a plugin stands between the two.
 */
public final class Terrain implements AutoCloseable {

    /** Above so many states of a world, chunks with a generator of a plugin go Paper's way: it may bring fluids that have no number yet. */
    private static final int ROOM = 160;

    /** What a generator of a plugin leaves to the game. Asked once per chunk, in the order of Paper. */
    public record Wish(@Nullable CustomChunkGenerator plugin, boolean caves, boolean surface, boolean noise) {

        private static final Wish ALL = new Wish(null, true, true, true);

        public static Wish of(final ChunkAccess chunk, final @Nullable CustomChunkGenerator plugin) {
            return plugin == null ? ALL : new Wish(plugin, plugin.shouldGenerateCaves(chunk), plugin.shouldGenerateSurface(chunk), plugin.shouldGenerateNoise(chunk));
        }
    }

    public final Steps steps;
    public final ChunkAccess chunk;
    /** Paper's object for this chunk. What it computes is computed when it is asked for. */
    public final NoiseChunk noiseChunk;
    public final Blender blender;
    private @Nullable Cells cells;
    private NoiseStep.@Nullable InChunk noise;
    private boolean plugin;
    // the column of the noise that Paper would have asked last
    private int lastX = 15;
    private int lastZ = 15;
    private boolean flowKnown;

    private Terrain(final Steps steps, final ChunkAccess chunk, final NoiseChunk noiseChunk, final Blender blender) {
        this.steps = steps;
        this.chunk = chunk;
        this.noiseChunk = noiseChunk;
        this.blender = blender;
    }

    /** Null: Paper's way for the whole chunk. So for chunks that only get what is below 0, for the debug options, and for the other side of a check. */
    public static @Nullable Terrain of(final NoiseGeneratorSettings settings, final RandomState random, final ChunkAccess chunk, final NoiseChunk noiseChunk, final Blender blender) {
        if (!(chunk instanceof final ProtoChunk proto) || chunk instanceof TerrainCheck.Twin || proto.isUpgrading() || SharedConstants.DEBUG_DISABLE_AQUIFERS
            || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION || SharedConstants.DEBUG_DISABLE_SURFACE || SharedConstants.DEBUG_DISABLE_CARVERS) {
            return null;
        }
        final Steps steps = Steps.of(settings, random);
        if (steps == null || steps.noise() == null && steps.ground() == null) {
            return null;
        }
        final NoiseSettings noise = settings.noiseSettings();
        if (chunk.getMinY() > noise.minY() || chunk.getMinY() + chunk.getHeight() < noise.minY() + noise.height()) {
            return null; // the noise is cut off at the ends of the world
        }
        for (final LevelChunkSection section : chunk.getSections()) {
            if (section.getStates().getClass() != PalettedContainer.class || !section.hasOnlyAir()) {
                return null; // of a plugin, or somebody has been here
            }
        }
        return new Terrain(steps, chunk, noiseChunk, blender);
    }

    /** The structures that shape the ground here. Null: none. */
    public @Nullable Beards beards() {
        final Beardifier beard = this.noiseChunk.weft$beard;
        return beard == null ? null : Beards.of(beard);
    }

    /** The answers of the noise of this chunk, from Weft's noise or from Paper's. */
    public NoiseStep.InChunk noise() {
        return Objects.requireNonNull(this.noise);
    }

    // ---- for NoiseChunk, if the noise is Weft's

    /** What the noise has at a column that Paper's code asks for. */
    public Cells raw(final int x, final int z) {
        final Cells cells = Objects.requireNonNull(this.cells);
        if (this.plugin && cells.surface[z << 4 | x] + cells.minY > this.steps.settings.noiseSettings().minY()) {
            this.lastX = x;
            this.lastZ = z;
            this.flowKnown = false;
        }
        return cells;
    }

    /** For a plugin, Paper lets a fluid flow or not as the block of the noise that was asked last. */
    public Aquifer aquifer() {
        if (this.noise == null && !this.late()) {
            return this.noise().aquifer();
        }
        if (this.plugin && !this.flowKnown) {
            this.flowKnown = true;
            this.noise().flows(Objects.requireNonNull(this.cells), this.lastX, this.lastZ);
        }
        return this.noise().aquifer();
    }

    /** The noise of a chunk whose plugin wants nothing of it, but has a fluid, for which Paper asks. False: it is Paper's noise now. */
    private boolean late() {
        final Cells own = this.cells;
        this.cells = Cells.take(this.chunk, this.steps.states);
        try {
            this.noise = Objects.requireNonNull(this.steps.noise()).fill(this, this.cells);
            if (this.noise == null) {
                this.noiseChunk.weft$serve(null);
                this.noiseChunk.weft$compute();
                this.noise = new Asked(this.noiseChunk, this.steps.settings);
                return false;
            }
            this.flowKnown = true;
            this.noise.flows(this.cells, 15, 15);
            return true;
        } finally {
            this.cells.give();
            this.cells = own;
        }
    }

    // ---- the chunk

    /** Instead of the whole of buildTerrain. False: Paper's code has to go on, with the columns of {@link #noiseChunk}. */
    public boolean build(
        final NoiseBasedChunkGenerator generator, final @Nullable ServerLevel level, final @Nullable WorldGenRegion region, final NoiseBiomeResolver noiseBiomes, final Set<Holder<Biome>> possibleBiomes,
        final Wish wish
    ) {
        this.plugin = wish.plugin() != null;
        final NoiseStep step = this.steps.noise();
        final GroundStep ground = this.steps.ground();
        final boolean known = ground != null && ground.knows(this, level, wish) && (!this.plugin || this.steps.states.count() <= ROOM);
        final boolean unused = this.plugin && !wish.noise() && !wish.surface() && !wish.caves() && known && step != null; // so a void world has no noise at all
        this.cells = Cells.take(this.chunk, this.steps.states);
        this.noise = step == null || unused ? null : step.fill(this, this.cells);
        final boolean own = this.noise != null || unused;
        if (own) {
            this.noiseChunk.weft$serve(this);
        } else {
            this.noiseChunk.weft$compute();
            this.noise = new Asked(this.noiseChunk, this.steps.settings);
        }
        if (!known || this.plugin && !own) {
            return false;
        }
        if (this.plugin) {
            this.plugin(Objects.requireNonNull(level), wish);
        } else if (!own) {
            for (int x = 0; x < 16; ++x) {
                for (int z = 0; z < 16; ++z) {
                    if (!this.column(this.noiseChunk.prepareColumn(x, z), x, z)) {
                        return false;
                    }
                }
            }
        }
        ground.build(this, this.cells, generator, level, region, noiseBiomes, possibleBiomes, wish);
        this.cells.write();
        if (wish.plugin() != null) {
            wish.plugin().buildSurface(this.chunk);
            wish.plugin().applyCarvers(this.chunk);
        }
        return true;
    }

    /** The plugin gets the noise and says what is there instead. */
    private void plugin(final ServerLevel level, final Wish wish) {
        final ChunkTerrainBuilder.NoiseColumnProvider columns =
            ChunkTerrainBuilder.noiseColumnProviderFor(this.chunk, this.noiseChunk, ChunkTerrainBuilder.weft$storage(this.chunk, level), wish.plugin(), wish.noise());
        if (this.noise != null) {
            this.aquifer(); // while the cells are still those of the noise
            this.cells.clear();
        }
        for (int x = 0; x < 16; ++x) {
            for (int z = 0; z < 16; ++z) {
                if (!this.column(columns.prepareColumn(x, z), x, z)) {
                    throw new IllegalStateException("more than 256 states in the ground of a world");
                }
            }
        }
    }

    /** False if a fluid has no number. */
    private boolean column(final NoiseColumn column, final int x, final int z) {
        final Cells cells = this.cells;
        final int lowest = column.minBlockY() - cells.minY;
        final int base = cells.at(x, column.minBlockY(), z);
        cells.surface[z << 4 | x] = lowest + column.topIndexY() + 1;
        for (int y = 0; y <= column.topIndexY(); ++y) {
            final BlockState state = column.getBlockForIndex(y);
            if (state == NoiseColumn.SOLID) {
                cells.ids[base + y] = (byte)States.SOLID;
            } else if (state != NoiseColumn.AIR) {
                final int id = cells.id(state);
                if (id == States.FULL) {
                    return false;
                }
                cells.ids[base + y] = (byte)id;
                if (column.scheduleFluidUpdateForIndex(y)) {
                    cells.update(base + y);
                }
            }
        }
        if (column.topIndexY() >= 0) {
            cells.changed(column.minBlockY(), column.topBlockY());
        }
        return true;
    }

    /** The carved blocks, for Paper's code. */
    public @Nullable CarvingMask mask(final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final NoiseBiomeResolver noiseBiomes) {
        final GroundStep ground = this.steps.ground();
        return ground != null ? ground.mask(this, generator, region, noiseBiomes) : generator.weft$carvingMask(this.chunk, this.blender, this.steps.random, region, noiseBiomes);
    }

    @Override
    public void close() {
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
        private @Nullable DensityVolume level;

        Asked(final NoiseChunk noise, final NoiseGeneratorSettings settings) {
            this.noise = noise;
            this.settings = settings;
        }

        @Override
        public int surfaceLevel(final int x, final int z) {
            if (this.levels == null) { // as MaterialRuleContext.getMinSurfaceLevel
                final DensityVolume all = this.noise.volume();
                this.level = new DensityVolume(all.sizeX(), 1, all.sizeZ(), all.minBlockX(), 0, all.minBlockZ());
                this.levels = DensityBuffer.createUnpooled(this.level.size());
                this.noise.cachingSamplers().get(this.settings.noiseRouter().chunkSurfaceLevel()).sampleVolume(this.levels, this.level);
            }
            return Mth.floor(this.levels.get(this.level.indexUnchecked(x, 0, z)));
        }

        @Override
        public Aquifer aquifer() {
            return this.noise.aquifer();
        }

        @Override
        public int highest() {
            return this.noise.weft$highest();
        }

        @Override
        public BlockValues values(final DensityFunction function) {
            return BlockValues.ofPaper(this.noise.cachingSamplers().get(function), function, this.noise.volumeWithBlocks());
        }

        @Override
        public boolean flows(final Cells cells, final int x, final int z) {
            return this.noise.aquifer().shouldScheduleFluidUpdate(); // nobody else has asked
        }
    }
}
