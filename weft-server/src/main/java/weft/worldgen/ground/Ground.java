package weft.worldgen.ground;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.SurfaceExtensions;
import weft.worldgen.Cells;
import weft.worldgen.States;
import weft.worldgen.Terrain;

/**
 * Turns the solid ground of one chunk into blocks: {@code ChunkTerrainBuilder.fillChunk} on {@link Cells}, by runs instead of block by block.
 *
 * <p>The columns are done in the order of the game, by x and then by z, each from the top down: the lists of ticking blocks and of the marks for fluids show it. In a column a run of solid
 * blocks is cut where the carvers begin and end. A carved block is asked for its rule only where the rules can give something that must not be carved.</p>
 */
final class Ground {

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    /** No rule has been asked yet. */
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final Terrain terrain;
    private final Cells cells;
    private final byte[] ids;
    private final int minY;
    private final int minX;
    private final int minZ;
    /** Between these heights the columns have places: those of the noise, or for a plugin all. */
    private final int lowest;
    private final int highest;
    private final @Nullable Surface rules;
    /** Without rules: what all solid ground becomes. */
    private final int plain;
    private final @Nullable CarvedBlocks carved;
    private final @Nullable Aquifer aquifer;
    /** A bit per height, counted from {@link #minY}: the rules may give a block that must not be carved. */
    private final long @Nullable [] uncarvable;
    private final boolean plugin;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    // the column
    private int x;
    private int z;
    private int base; // the place of the height 0 of the world in ids
    private int top; // the height above its highest block
    private int carvedColumn; // x * 16 + z in the chunk, or -1 if nothing is carved in it
    private boolean carvedTop;
    private boolean flows; // for a plugin, all fluids of the column

    /**
     * @param rules null: all solid ground becomes the state plain
     * @param carved null: nothing is carved
     */
    Ground(final Terrain terrain, final Cells cells, final @Nullable Surface rules, final int plain, final @Nullable CarvedBlocks carved, final long @Nullable [] uncarvable, final boolean plugin,
        final int lowest, final int highest) {
        this.terrain = terrain;
        this.cells = cells;
        this.ids = cells.ids;
        this.minY = cells.minY;
        this.minX = terrain.chunk.getPos().getMinBlockX();
        this.minZ = terrain.chunk.getPos().getMinBlockZ();
        this.lowest = lowest;
        this.highest = highest;
        this.rules = rules;
        this.plain = plain;
        this.carved = carved;
        this.aquifer = carved == null ? null : terrain.noise().aquifer();
        this.uncarvable = uncarvable;
        this.plugin = plugin;
    }

    void build(final @Nullable Set<Holder<Biome>> possibleBiomes) {
        boolean tops = this.rules != null && possibleBiomes == null;
        if (this.rules != null && !tops) {
            for (final Holder<Biome> biome : possibleBiomes) {
                tops |= biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN);
            }
        }
        final SurfaceExtensions extensions = this.terrain.steps.random.materialSystem().surfaceExtensions();
        final Pillar pillar = tops ? new Pillar() : null;
        final Icebergs icebergs = tops ? new Icebergs() : null;
        for (int i = 0; i < 16; ++i) {
            for (int k = 0; k < 16; ++k) {
                this.x = this.minX + i;
                this.z = this.minZ + k;
                this.base = this.cells.at(i, 0, k);
                this.carvedColumn = this.carved != null && this.carved.any(i << 4 | k) ? i << 4 | k : -1;
                this.carvedTop = false;
                if (this.plugin && this.carved != null) {
                    this.flows = this.aquifer.shouldScheduleFluidUpdate(); // from the last block that was carved, which is what Paper's columns for plugins do
                }
                final int start = this.top = this.minY + this.cells.surface[k << 4 | i];
                Holder<Biome> biome = null;
                if (this.rules != null) {
                    this.rules.begin(this.x, this.z);
                    if (tops) { // else the biome at the top makes no difference
                        biome = this.rules.biomeAt(start);
                        if (biome.is(Biomes.ERODED_BADLANDS)) {
                            extensions.extendErodedBadlands(pillar, this.x, this.z);
                        }
                    }
                }
                this.column();
                if (tops && (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN))) {
                    extensions.extendFrozenOcean(this.rules.level(), biome.value(), icebergs, this.x, this.z, start);
                }
            }
        }
    }

    // ---- what the code of the game sees

    /** The column as the noise has left it. */
    private final class Pillar extends NoiseColumn {

        Pillar() {
            super(Ground.this.lowest, 0);
        }

        @Override
        public @Nullable BlockState getBlock(final int blockY) {
            return blockY < Ground.this.lowest || blockY > Ground.this.highest ? AIR : Ground.this.cells.state(Ground.this.ids[Ground.this.base + blockY] & 255);
        }

        @Override
        public int topBlockY() {
            return Ground.this.top - 1;
        }

        @Override
        public int maxBlockY() {
            return Ground.this.highest;
        }

        @Override
        public void setSolid(final int blockY) {
            Ground.this.ids[Ground.this.base + blockY] = States.SOLID;
            Ground.this.cells.changed(blockY, blockY);
            Ground.this.top = Math.max(Ground.this.top, blockY + 1);
        }
    }

    /** The column when all of its blocks are there. */
    private final class Icebergs implements BlockColumn {

        @Override
        public BlockState getBlock(final int blockY) {
            final int up = blockY - Ground.this.minY;
            return up < 0 || up >= Ground.this.cells.height ? Blocks.VOID_AIR.defaultBlockState() : Ground.this.cells.state(Ground.this.ids[Ground.this.base + blockY] & 255);
        }

        @Override
        public void setBlock(final int blockY, final BlockState state) {
            final int up = blockY - Ground.this.minY;
            if (up < 0 || up >= Ground.this.cells.height || Ground.this.carvedColumn >= 0 && Ground.this.carved.has(Ground.this.carvedColumn, blockY)) {
                return;
            }
            Ground.this.cells.set(Ground.this.x & 15, blockY, Ground.this.z & 15, Ground.this.id(state));
            if (!state.getFluidState().isEmpty()) {
                Ground.this.mark(blockY);
            }
        }
    }

    private int id(final BlockState state) {
        final int id = this.cells.id(state);
        if (id == States.FULL) {
            throw new IllegalStateException("more than 256 states in the ground of a world");
        }
        return id;
    }

    private void mark(final int y) {
        this.terrain.chunk.markPosForPostProcessing(this.pos.set(this.x, y, this.z));
    }

    // ---- a column

    /** {@code ChunkTerrainBuilder.fillColumn} */
    private void column() {
        int depth = 0; // solid blocks since the last air
        int water = Surface.DRY;
        int y = this.top - 1;
        while (y >= this.lowest) {
            final int id = this.ids[this.base + y] & 255;
            final int bottom = this.sameDownFrom(y, id);
            if (id == States.SOLID) {
                if (this.rules != null) {
                    this.rules.run(bottom, bottom == this.lowest ? this.lowest + DimensionType.WAY_BELOW_MIN_Y : bottom, water);
                }
                this.solid(y, bottom, depth);
                depth += y - bottom + 1;
            } else {
                if (id == 0) {
                    depth = 0;
                    water = Surface.DRY;
                } else {
                    if (water == Surface.DRY) {
                        water = y + 1;
                    }
                    this.fluid(y, bottom, id);
                }
                if (this.carvedTop && (this.carvedColumn < 0 || !this.carved.has(this.carvedColumn, y) || this.carved.sameDownTo(this.carvedColumn, y, bottom) != bottom)) {
                    this.carvedTop = false;
                }
            }
            y = bottom - 1;
        }
    }

    /** The lowest height of the blocks from y on that have the same number. */
    private int sameDownFrom(final int y, final int id) {
        final int base = this.base;
        final long pattern = id * 0x0101010101010101L;
        int at = y;
        while (at >= this.lowest + 7) {
            final long different = (long)LONGS.get(this.ids, base + at - 7) ^ pattern;
            if (different != 0L) {
                return at - (Long.numberOfLeadingZeros(different) >>> 3) + 1;
            }
            at -= 8;
        }
        while (at >= this.lowest && (this.ids[base + at] & 255) == id) {
            --at;
        }
        return at + 1;
    }

    /** A fluid of the noise. */
    private void fluid(final int from, final int last, final int id) {
        if ((this.cells.kind(id) & Cells.TICKS) != 0) {
            this.ticks(from, last);
        }
        if (this.plugin && this.carved != null) {
            if (this.flows) {
                for (int y = from; y >= last; --y) {
                    this.mark(y);
                }
            }
        } else if (this.cells.updates(this.base + last, this.base + from + 1)) {
            for (int y = from; y >= last; --y) {
                if (this.cells.updates(this.base + y)) {
                    this.mark(y);
                }
            }
        }
    }

    private void ticks(final int from, final int last) {
        for (int y = from; y >= last; --y) {
            this.cells.ticks(this.x & 15, y, this.z & 15);
        }
    }

    /** Solid blocks above each other, with so many over them. */
    private void solid(final int from, final int bottom, final int depth) {
        int y = from;
        while (y >= bottom) {
            final int last = this.carvedColumn < 0 ? bottom : this.carved.sameDownTo(this.carvedColumn, y, bottom);
            if (this.carvedColumn >= 0 && this.carved.has(this.carvedColumn, y)) {
                for (; y >= last; --y) {
                    this.carve(y, depth + from - y + 1);
                }
                continue;
            }
            if (this.carvedTop) {
                this.keep(y, this.one(y, depth + from - y + 1));
                --y;
            }
            if (this.rules == null) {
                if (y >= last) {
                    this.place(y, last, this.plain);
                }
                y = last - 1;
                continue;
            }
            while (y >= last) {
                final int id = this.rules.result(y, depth + from - y + 1);
                final int until = Math.max(this.rules.until(), last);
                if (id == Rules.BANDS) {
                    for (int at = y; at >= until; --at) {
                        this.place(at, at, this.rules.band(at));
                    }
                } else {
                    this.place(y, until, id);
                }
                y = until - 1;
            }
        }
    }

    /** What the rules say about one block. */
    private int one(final int y, final int depth) {
        if (this.rules == null) {
            return this.plain;
        }
        final int id = this.rules.result(y, depth);
        return id == Rules.BANDS ? this.rules.band(y) : id;
    }

    private void carve(final int y, final int depth) {
        int id = UNKNOWN;
        if (this.uncarvable != null && (this.uncarvable[y - this.minY >> 6] >>> y - this.minY & 1L) != 0L) {
            id = this.one(y, depth);
            if (id != Rules.NOTHING && (this.cells.kind(id) & Cells.UNCARVABLE) != 0) {
                this.keep(y, id);
                return;
            }
        }
        final BlockState state = this.aquifer.computeSubstance(this.x, y, this.z, 0.0);
        if (state == NoiseColumn.SOLID) {
            this.keep(y, id == UNKNOWN ? this.one(y, depth) : id);
            return;
        }
        this.carvedTop |= depth == 1;
        if (state == NoiseColumn.AIR) {
            this.ids[this.base + y] = 0;
            return;
        }
        final int fluid = this.id(state);
        this.ids[this.base + y] = (byte)fluid;
        if ((this.cells.kind(fluid) & Cells.TICKS) != 0) {
            this.ticks(y, y);
        }
        if (this.aquifer.shouldScheduleFluidUpdate()) {
            this.mark(y);
        }
    }

    /** A block that is not carved, and may be the first one below those that are: then dirt becomes what is on top here. */
    private void keep(final int y, final int id) {
        int now = id;
        if (this.carvedTop) {
            this.carvedTop = false;
            if (id != Rules.NOTHING && this.rules != null && this.cells.state(id).is(Blocks.DIRT)) {
                now = this.rules.top(y);
            }
        }
        this.place(y, y, now);
    }

    /** Where solid ground was. Nothing is air. */
    private void place(final int from, final int last, final int id) {
        final int number = id == Rules.NOTHING ? 0 : id;
        if (from == last) {
            this.ids[this.base + from] = (byte)number;
        } else {
            Arrays.fill(this.ids, this.base + last, this.base + from + 1, (byte)number);
        }
        final int kind = this.cells.kind(number);
        if ((kind & (Cells.TICKS | Cells.FLUID)) != 0) {
            if ((kind & Cells.TICKS) != 0) {
                this.ticks(from, last);
            }
            if ((kind & Cells.FLUID) != 0) {
                for (int y = from; y >= last; --y) {
                    this.mark(y);
                }
            }
        }
    }
}
