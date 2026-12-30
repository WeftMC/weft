package weft.worldgen.ground;

import java.lang.ref.SoftReference;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.worldgen.Cells;
import weft.worldgen.GroundStep;
import weft.worldgen.Steps;
import weft.worldgen.Terrain;

/** Surface and carvers of a world by rules that are laid flat: {@link Rules}, {@link Surface}, {@link CarverPaths}, {@link Ground}. */
public final class CompiledGround implements GroundStep {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    static final Switch SURFACE = Switch.of("gen.surface", true);
    static final Switch CARVERS = Switch.of("gen.carvers", true);
    /** The way of the carvers of a chunk is gone once for all chunks around it. */
    static final Switch PATHS = Switch.of("gen.carverpaths", true);
    private static final int SIDE = 64; // chunks along x and z that have different places in the table

    private final Steps steps;
    private volatile @Nullable Rules rules;
    /**
     * Ways of carvers by the chunk where they start. A place holds the last one that was made for it: one that is not there is made again. What is in here is never changed. All of them can be
     * some 15 MB, so they may go when memory is short and nobody makes chunks.
     */
    private volatile SoftReference<AtomicReferenceArray<CarverPaths>> paths = new SoftReference<>(null);

    private CompiledGround(final Steps steps) {
        this.steps = steps;
    }

    /** Null: Paper's way. */
    public static @Nullable GroundStep make(final Steps steps) throws ReflectiveOperationException {
        return SURFACE.enabled() || CARVERS.enabled() ? new CompiledGround(steps) : null;
    }

    /** The rules for these heights, see {@link Rules#unknown}. */
    Rules rules(final VerticalAnchor.Context context, final @Nullable ServerLevel level, final int minY, final int height) {
        final Boolean flat = level == null ? null : level.paperConfig().environment.generateFlatBedrock; // may be changed while the server runs
        Rules rules = this.rules;
        if (rules == null || !rules.fits(this.steps, context, flat, minY, height)) {
            rules = new Rules(this.steps, context, flat, minY, height);
            if (rules.unknown != null) {
                LOGGER.info("[weft] The surface of a world is made the usual way: {}", rules.unknown);
            }
            this.rules = rules;
        }
        return rules;
    }

    @Override
    public boolean knows(final Terrain terrain, final @Nullable ServerLevel level, final Terrain.Wish wish) {
        return SURFACE.on() && (!wish.surface() || this.rules(this.steps.random.verticalAnchors(), level, terrain.chunk.getMinY(), terrain.chunk.getHeight()).unknown == null);
    }

    @Override
    public void build(
        final Terrain terrain, final Cells cells, final NoiseBasedChunkGenerator generator, final @Nullable ServerLevel level, final @Nullable WorldGenRegion region,
        final NoiseBiomeResolver noiseBiomes, final Set<Holder<Biome>> possibleBiomes, final Terrain.Wish wish
    ) {
        final CarvedBlocks carved = wish.caves() ? this.carved(terrain, generator, region, noiseBiomes) : null;
        final Rules rules = wish.surface() ? this.rules(this.steps.random.verticalAnchors(), level, terrain.chunk.getMinY(), terrain.chunk.getHeight()) : null;
        final boolean plugin = wish.plugin() != null;
        final int plain = rules != null ? 0 : cells.id(wish.plugin().getLegacyDefaultNoiseBlockState());
        final NoiseSettings noise = this.steps.settings.noiseSettings();
        new Ground(
            terrain, cells, rules == null ? null : new Surface(terrain, rules, cells, possibleBiomes), plain, carved, carved == null ? null : rules != null ? rules.uncarvable(cells) : null, plugin,
            plugin ? cells.minY : noise.minY(), plugin ? cells.minY + cells.height - 1 : noise.minY() + noise.height() - 1
        ).build(possibleBiomes);
    }

    @Override
    public @Nullable CarvingMask mask(final Terrain terrain, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final NoiseBiomeResolver noiseBiomes) {
        if (!CARVERS.on()) {
            return generator.weft$carvingMask(terrain.chunk, terrain.blender, this.steps.random, region, noiseBiomes);
        }
        final CarvedBlocks carved = this.carved(terrain, generator, region, noiseBiomes);
        return carved == null ? null : carved.mask();
    }

    /** {@code generateCarvingMask}: what the carvers of 17x17 chunks want to take away here. Null: nothing. */
    private @Nullable CarvedBlocks carved(final Terrain terrain, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final NoiseBiomeResolver noiseBiomes) {
        final ChunkPos pos = terrain.chunk.getPos();
        final VerticalAnchor.Context context = this.steps.random.verticalAnchors();
        final LevelHeightAccessor heights = terrain.chunk.getHeightAccessorForGeneration();
        final int minY = Math.max(context.minY(), heights.getMinY()) + 1;
        final int maxY = Math.min(context.maxY(), heights.getMaxY()) - 7; // not for chunks from before 1.18, they are not here
        if (CARVERS.on() && maxY >= minY) {
            final CarvedBlocks carved = new CarvedBlocks(pos.getMinBlockX(), pos.getMinBlockZ(), context.minY(), minY, maxY);
            this.carve(terrain, context, generator, region, noiseBiomes, carved);
            if (!carved.outside) {
                final CarvingMask.Filter filter = terrain.blender.getCarvingFilter();
                if (filter != null && !carved.isEmpty()) {
                    carved.filter(filter);
                }
                return carved.isEmpty() ? null : carved;
            }
        }
        final CarvingMask paper = generator.weft$carvingMask(terrain.chunk, terrain.blender, this.steps.random, region, noiseBiomes);
        return paper == null ? null : CarvedBlocks.of(paper, pos.getMinBlockX(), pos.getMinBlockZ(), context.minY());
    }

    private void carve(
        final Terrain terrain, final VerticalAnchor.Context context, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final NoiseBiomeResolver noiseBiomes,
        final CarvedBlocks carved
    ) {
        final ChunkPos pos = terrain.chunk.getPos();
        final CarvedBlocks paper = Weft.VERIFY ? new CarvedBlocks(pos.getMinBlockX(), pos.getMinBlockZ(), context.minY(), carved.minY(), carved.maxY()) : null;
        final AtomicReferenceArray<CarverPaths> kept = PATHS.on() ? this.table() : null;
        for (int dx = -8; dx <= 8; ++dx) {
            for (int dz = -8; dz <= 8; ++dz) {
                final int x = pos.x() + dx;
                final int z = pos.z() + dz;
                final Iterable<Holder<WorldCarver>> carvers = generator.weft$carvers(region, noiseBiomes, x, z);
                if (kept != null) {
                    final CarverPaths paths = this.paths(kept, x, z, carvers, context);
                    if (!paths.direct) {
                        carved.add(paths);
                        if (paper != null) {
                            this.direct(context, carvers, pos, x, z, paper);
                        }
                        continue;
                    }
                }
                this.direct(context, carvers, pos, x, z, carved);
                if (paper != null) {
                    this.direct(context, carvers, pos, x, z, paper);
                }
            }
        }
        if (paper != null) {
            Verify.check("gen.carverpaths", carved.same(paper), () -> "chunk " + pos.x() + " " + pos.z());
        }
    }

    private void direct(final VerticalAnchor.Context context, final Iterable<Holder<WorldCarver>> carvers, final ChunkPos chunk, final int x, final int z, final CarvedBlocks carved) {
        final long seed = this.steps.random.seed();
        final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        int index = 0;
        for (final Holder<WorldCarver> carver : carvers) {
            random.setLargeFeatureSeed(seed + index++, x, z);
            if (carver.value().isStartChunk(random)) {
                carver.value().carve(context, random, chunk, new ChunkPos(x, z), carved);
            }
        }
    }

    private AtomicReferenceArray<CarverPaths> table() {
        AtomicReferenceArray<CarverPaths> table = this.paths.get();
        if (table == null) { // two threads can both make one, then what is in the other one is lost
            table = new AtomicReferenceArray<>(SIDE * SIDE);
            this.paths = new SoftReference<>(table);
        }
        return table;
    }

    private CarverPaths paths(final AtomicReferenceArray<CarverPaths> table, final int x, final int z, final Iterable<Holder<WorldCarver>> carvers, final VerticalAnchor.Context context) {
        final int place = (x & SIDE - 1) * SIDE + (z & SIDE - 1);
        CarverPaths paths = table.get(place);
        if (paths == null || !paths.is(x, z, carvers, context)) {
            paths = CarverPaths.of(this.steps.random.seed(), x, z, carvers, context);
            table.set(place, paths);
        }
        return paths;
    }
}
