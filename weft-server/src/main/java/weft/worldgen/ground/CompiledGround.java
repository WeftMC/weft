package weft.worldgen.ground;

import java.lang.ref.SoftReference;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.worldgen.Cells;
import weft.worldgen.GroundStep;
import weft.worldgen.Steps;
import weft.worldgen.Terrain;

/** Surface and carvers of a world by rules that are laid flat: {@link Rules}, {@link Surface}, {@link CarverPaths}, {@link Carving}. */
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
    Rules rules(final WorldGenerationContext context, final int minY, final int height) {
        Boolean flat = null;
        try {
            flat = context.level().paperConfig().environment.generateFlatBedrock; // may be changed while the server runs
        } catch (final NullPointerException e) {
            // no level: only a rule that asks for it cannot do without
        }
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
    public boolean surface(final Terrain terrain, final WorldGenerationContext context, final BiomeManager biomes, final Set<Holder<Biome>> possibleBiomes) {
        if (!SURFACE.on()) {
            return false;
        }
        final Rules rules = this.rules(context, terrain.chunk.getMinY(), terrain.chunk.getHeight());
        if (rules.unknown != null) {
            return false;
        }
        final Cells cells = terrain.cells();
        if (cells == null || rules.ores.length != 0 && !this.oresFit(rules, cells, possibleBiomes)) {
            return false;
        }
        new Surface(terrain, rules, cells, biomes, possibleBiomes, false).build();
        return true;
    }

    /**
     * Whether all blocks that an ore vein may be asked for lie in the volume for which Paper computes the densities at once: from the lowest height of the noise up to the highest section that
     * has blocks. Outside it asks for single blocks, which are rounded in another way. Only the pillars of the eroded badlands or a plugin can bring blocks there.
     */
    private boolean oresFit(final Rules rules, final Cells cells, final @Nullable Set<Holder<Biome>> possibleBiomes) {
        int highest = 0;
        for (final int height : cells.surface) {
            highest = Math.max(highest, height);
        }
        final NoiseSettings noise = this.steps.settings.noiseSettings();
        final int top = cells.minY + (highest + 15 & ~15) - 1;
        int from = Integer.MAX_VALUE;
        int to = Integer.MIN_VALUE;
        for (final Rules.Ore ore : rules.ores) {
            from = Math.min(from, ore.lowest());
            to = Math.max(to, ore.highest());
        }
        if (to > top) {
            if (possibleBiomes == null) {
                return false;
            }
            for (final Holder<Biome> biome : possibleBiomes) {
                if (biome.is(Biomes.ERODED_BADLANDS)) {
                    return false;
                }
            }
        }
        if (top >= noise.minY() + noise.height() && to >= noise.minY() + noise.height()) {
            return false;
        }
        for (int y = from; y < noise.minY(); ++y) {
            for (int column = 0; column < 256; ++column) {
                if (cells.ids[column * cells.height + y - cells.minY] != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public boolean carve(
        final Terrain terrain, final WorldGenerationContext context, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final BiomeResolver uncached,
        final BiomeManager biomes
    ) {
        if (!CARVERS.on()) {
            return false;
        }
        final CarvedBlocks carved = this.carved(terrain, context, generator, region, uncached);
        if (carved.outside) {
            return false;
        }
        if (carved.isEmpty()) {
            return true;
        }
        final Cells cells = terrain.cells();
        if (cells == null) {
            return false;
        }
        final Rules rules = this.rules(context, terrain.chunk.getMinY(), terrain.chunk.getHeight());
        new Carving(terrain, context, cells, rules.unknown == null ? rules : null, biomes.withDifferentSource(uncached)).carve(carved);
        return true;
    }

    /** The first half of {@code generateCarvers}: what the carvers of 17x17 chunks want to take away here. */
    private CarvedBlocks carved(final Terrain terrain, final WorldGenerationContext context, final NoiseBasedChunkGenerator generator, final @Nullable WorldGenRegion region, final BiomeResolver uncached) {
        final ChunkPos pos = terrain.chunk.getPos();
        final int minGenY = context.getMinGenY();
        final int maxY = minGenY + context.getGenDepth() - 1 - 7; // not for chunks from before 1.18, they are not here
        final CarvedBlocks carved = new CarvedBlocks(pos.getMinBlockX(), pos.getMinBlockZ(), minGenY, minGenY + 1, maxY);
        final CarvedBlocks paper = Weft.VERIFY ? new CarvedBlocks(pos.getMinBlockX(), pos.getMinBlockZ(), minGenY, minGenY + 1, maxY) : null;
        final AtomicReferenceArray<CarverPaths> kept = PATHS.on() ? this.table() : null;
        for (int dx = -8; dx <= 8; ++dx) {
            for (int dz = -8; dz <= 8; ++dz) {
                final int x = pos.x() + dx;
                final int z = pos.z() + dz;
                final Iterable<Holder<WorldCarver>> carvers = generator.weft$carvers(region, uncached, x, z);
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
        return carved;
    }

    private void direct(final WorldGenerationContext context, final Iterable<Holder<WorldCarver>> carvers, final ChunkPos chunk, final int x, final int z, final CarvedBlocks carved) {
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

    private CarverPaths paths(final AtomicReferenceArray<CarverPaths> table, final int x, final int z, final Iterable<Holder<WorldCarver>> carvers, final WorldGenerationContext context) {
        final int place = (x & SIDE - 1) * SIDE + (z & SIDE - 1);
        CarverPaths paths = table.get(place);
        if (paths == null || !paths.is(x, z, carvers, context)) {
            paths = CarverPaths.of(this.steps.random.seed(), x, z, carvers, context);
            table.set(place, paths);
        }
        return paths;
    }
}
