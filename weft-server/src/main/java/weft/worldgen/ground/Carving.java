package weft.worldgen.ground;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import weft.Switch;
import weft.Verify;
import weft.Weft;
import weft.worldgen.Cells;
import weft.worldgen.States;
import weft.worldgen.Terrain;

/** Takes the carved blocks out of a chunk: {@code NoiseBasedChunkGenerator.applyCarvingMask} on {@link Cells}. */
final class Carving {

    /** The block below carved grass by the rules that are there, and not by rules made for it. */
    static final Switch TOP_MATERIAL = Switch.of("gen.topmaterial", true);

    private final Terrain terrain;
    private final WorldGenerationContext context;
    private final Cells cells;
    private final @Nullable Rules rules;
    private final BiomeManager biomes;
    private final int minX;
    private final int minZ;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private @Nullable Surface surface;

    /** @param rules null: not known, the game has to say what the top material is */
    Carving(final Terrain terrain, final WorldGenerationContext context, final Cells cells, final @Nullable Rules rules, final BiomeManager biomes) {
        this.terrain = terrain;
        this.context = context;
        this.cells = cells;
        this.rules = TOP_MATERIAL.on() ? rules : null;
        this.biomes = biomes;
        this.minX = terrain.chunk.getPos().getMinBlockX();
        this.minZ = terrain.chunk.getPos().getMinBlockZ();
    }

    /** The order of the game: columns by x, then by z, in a column the runs from below, a run from the top. */
    void carve(final CarvedBlocks carved) {
        final CarvingMask.Filter filter = this.terrain.blender.getCarvingFilter();
        final Aquifer aquifer = this.terrain.noise().aquifer();
        final int height = carved.words * 64;
        for (int column = 0; column < 256; ++column) {
            if ((carved.columns[column >> 6] >>> column & 1L) == 0L) {
                continue;
            }
            int from = next(carved.bits, column * carved.words, 0, height, 0L);
            while (from < height) {
                final int to = next(carved.bits, column * carved.words, from, height, -1L);
                this.run(column >> 4, column & 15, from + carved.minY(), to - 1 + carved.minY(), filter, aquifer);
                from = next(carved.bits, column * carved.words, to, height, 0L);
            }
        }
    }

    /** The first height from there on with a bit that is set (flip 0) or not set (flip -1), or the height above all. */
    private static int next(final long[] bits, final int base, final int from, final int height, final long flip) {
        int at = from;
        while (at < height) {
            final long word = (bits[base + (at >> 6)] ^ flip) & -1L << at;
            if (word != 0L) {
                return (at & ~63) + Long.numberOfTrailingZeros(word);
            }
            at = (at & ~63) + 64;
        }
        return height;
    }

    private void run(final int x, final int z, final int bottomY, final int topY, final CarvingMask.@Nullable Filter filter, final Aquifer aquifer) {
        final Cells cells = this.cells;
        final int base = cells.at(x, cells.minY, z) - cells.minY;
        boolean grass = false;
        int last = -1;
        for (int y = topY; y >= bottomY; --y) {
            if (filter != null && !filter.test(x, y, z)) {
                continue;
            }
            final int old = cells.ids[base + y] & 255;
            final int kind = cells.kind(old);
            if ((kind & Cells.UNCARVABLE) != 0) {
                continue;
            }
            if (!grass && old != last && (kind & Cells.NOT_AIR) != 0) {
                last = old;
                final BlockState state = cells.state(x, y, z);
                grass = state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM);
            }
            final BlockState state = aquifer.computeSubstance(this.minX + x, y, this.minZ + z, 0.0);
            if (state == null) {
                continue;
            }
            final int id = cells.id(state);
            cells.set(x, y, z, id);
            final boolean fluid = (cells.kind(id) & Cells.FLUID) != 0;
            if (fluid && aquifer.shouldScheduleFluidUpdate()) {
                this.terrain.chunk.markPosForPostProcessing(this.pos.set(this.minX + x, y, this.minZ + z));
            }
            if (grass && cells.state(x, y - 1, z).is(Blocks.DIRT)) {
                final int top = this.top(this.minX + x, y - 1, this.minZ + z, fluid);
                if (top != Rules.NOTHING) {
                    cells.set(x, y - 1, z, top);
                    if ((cells.kind(top) & Cells.FLUID) != 0) {
                        this.terrain.chunk.markPosForPostProcessing(this.pos.set(this.minX + x, y - 1, this.minZ + z));
                    }
                }
            }
        }
    }

    private int top(final int x, final int y, final int z, final boolean fluid) {
        if (this.rules == null) {
            return this.paperTop(x, y, z, fluid);
        }
        if (this.surface == null) {
            this.surface = new Surface(this.terrain, this.rules, this.cells, this.biomes, null, true);
        }
        final int top = this.surface.top(x, y, z, fluid);
        if (Weft.VERIFY) {
            final int paper = this.paperTop(x, y, z, fluid);
            Verify.check("gen.topmaterial", top == paper, () -> x + " " + y + " " + z + ": " + top + ", Paper " + paper);
        }
        return top;
    }

    @SuppressWarnings("deprecation")
    private int paperTop(final int x, final int y, final int z, final boolean fluid) {
        this.terrain.chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG).weft$set(this.cells.surface); // for the slope
        final Optional<BlockState> top = this.terrain.steps.random.surfaceSystem().topMaterial(this.terrain.steps.settings.materialRule().value(), this.terrain.steps.random, this.context,
            this.biomes::getBiome, this.terrain.chunk, this.terrain.noiseChunk.cachingSamplers(), new BlockPos(x, y, z), fluid);
        if (top.isEmpty()) {
            return Rules.NOTHING;
        }
        final int id = this.cells.id(top.get());
        if (id == States.FULL) {
            throw new IllegalStateException("more than 256 states in the ground of a world");
        }
        return id;
    }
}
