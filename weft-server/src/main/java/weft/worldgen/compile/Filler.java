package weft.worldgen.compile;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Beards;
import weft.worldgen.BlockValues;
import weft.worldgen.Cells;
import weft.worldgen.NoiseStep;
import weft.worldgen.Terrain;

/** Fills one chunk after the other and answers the questions about it. All that is written to while a chunk is made is here: one per thread that generates. */
final class Filler implements NoiseStep.InChunk {

    private final World world;
    private final World.Tables tables;
    private final Points points;
    private final Work[] density;
    private final @Nullable Water water;
    private final Map<Program, Work[]> ores = new HashMap<>();
    private final @Nullable Rows ownRows;
    private final byte[] row = new byte[64];
    private final byte[] rowIds = new byte[64];
    private final int[] tops = new int[16];
    private final int[] surface = new int[256];
    private boolean surfaceKnown;
    private Rows rows;
    private int minX;
    private int minZ;
    private @Nullable NoiseChunk noiseChunk;
    private NoiseGeneratorSettings settings;

    // blocks whose order counts: a bit per block in the order of doFill, z, then x, then y downwards
    private long[] ticks = new long[0];
    private long[] marks = new long[0];
    private boolean anyTicks;
    private boolean anyMarks;

    Filler(final World world, final World.Tables tables) {
        this.world = world;
        this.tables = tables;
        this.points = new Points(world.points);
        this.density = this.works(world.density);
        this.water = world.water == null ? null : new Water(world.water, this.points);
        this.ownRows = world.keeps() ? null : new Rows(world.layout, world.blended ? 6 : 5);
    }

    private Work[] works(final Program program) {
        final Work[] works = new Work[program.slabs.length];
        for (int i = 0; i < works.length; ++i) {
            works[i] = new Work(program, i, this.points, this.tables.edges(program, i));
        }
        return works;
    }

    Rows rows() {
        return this.rows;
    }

    Points points() {
        return this.points;
    }

    void begin(final int minX, final int minZ) {
        this.minX = minX;
        this.minZ = minZ;
        this.surfaceKnown = false;
        if (this.ownRows != null) {
            this.ownRows.clear();
            this.rows = this.ownRows;
        } else {
            this.rows = this.tables.rows;
        }
    }

    void begin(final Terrain terrain) {
        this.begin(terrain.chunk.getPos().getMinBlockX(), terrain.chunk.getPos().getMinBlockZ());
        this.noiseChunk = terrain.noiseChunk;
        this.settings = terrain.steps.settings;
        this.points.old = terrain.noiseChunk.weft$blend;
        if (this.water != null) {
            this.water.begin(this.rows, this.minX, this.minZ, this.minX + 15, this.minZ + 15);
        }
    }

    @Override
    public void done() {
        this.rows = null;
        this.noiseChunk = null;
        this.settings = null;
        this.points.old = null;
        for (final Work work : this.density) {
            work.end();
        }
        for (final Work[] works : this.ores.values()) {
            for (final Work work : works) {
                if (work.begun()) {
                    work.share();
                }
                work.end();
            }
        }
        if (this.water != null) {
            this.water.end();
        }
        this.tables.idle.add(this);
    }

    // ---- the chunk

    void fill(final Terrain terrain) {
        final Cells cells = terrain.empty();
        final Beards beards = terrain.beards();
        final int words = 256 * cells.height >> 6;
        if (this.ticks.length != words) {
            this.ticks = new long[words];
            this.marks = new long[words];
        }
        this.anyTicks = false;
        this.anyMarks = false;
        final boolean[] ticking = new boolean[3];
        final boolean[] fluid = new boolean[3];
        for (int i = 0; i < 3; ++i) {
            final int kind = cells.kind(this.world.fluids[i]);
            ticking[i] = (kind & Cells.TICKS) != 0;
            fluid[i] = (kind & Cells.FLUID) != 0;
        }
        final boolean stoneTicks = (cells.kind(this.world.stone) & Cells.TICKS) != 0;
        Arrays.fill(this.tops, 0);
        for (final Work work : this.density) {
            work.begin(this.minX, this.minZ, this.rows, beards);
            work.take();
            work.decide(0, work.solid.length, work.all());
            this.walls(work);
            for (int column = 0; column < work.solid.length; ++column) {
                this.column(cells, work, column, ticking, stoneTicks, fluid);
            }
        }
        for (final Work work : this.density) {
            work.share();
        }
        this.heights(cells);
        terrain.chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG); // also if there is no block at all
        terrain.chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        this.order(terrain, cells);
        if (Work.COUNT) {
            Work.CHUNKS.increment();
            CompiledNoise.LOGGER.info("weft-gen-count {}, {}", Work.counts(), this.world.density.counts());
        }
    }

    /** Cells that may have walls between fluids need the exact density. All at once: so each corner is visited only once more. */
    private void walls(final Work work) {
        if (this.water == null && !this.world.paperWater) {
            return;
        }
        final Program program = work.program;
        for (int column = 0; column < work.solid.length; ++column) {
            long walls = 0L;
            for (long left = work.all() & ~work.solid[column]; left != 0L; left &= left - 1L) {
                final int c = Long.numberOfTrailingZeros(left);
                final int y = work.slab.minY + c * program.cellY;
                if (this.water == null || y <= this.water.skipAbove() && !this.water.cell(this.minX + column % program.across * program.cellXz, y,
                    this.minZ + column / program.across * program.cellXz, program.cellXz, program.cellY, this.row)) {
                    walls |= left & -left;
                }
            }
            work.walls[column] = walls;
            work.value(column, walls);
        }
        work.settleValues();
    }

    /** Writes the blocks of a column of cells. */
    private void column(final Cells cells, final Work work, final int column, final boolean[] ticking, final boolean stoneTicks, final boolean[] fluid) {
        final Program program = work.program;
        final int xz = program.cellXz;
        final int cellY = program.cellY;
        final int x0 = column % program.across * xz;
        final int z0 = column / program.across * xz;
        final byte stone = (byte)this.world.stone;
        for (long left = work.solid[column]; left != 0L; ) { // solid cells above each other in one go
            final int from = Long.numberOfTrailingZeros(left);
            final int to = from + Long.numberOfTrailingZeros(~(left >>> from));
            left &= -1L << to;
            final int y = work.slab.minY + from * cellY;
            final int height = (to - from) * cellY;
            for (int z = z0; z < z0 + xz; ++z) {
                for (int x = x0; x < x0 + xz; ++x) {
                    final int at = cells.at(x, y, z);
                    Arrays.fill(cells.ids, at, at + height, stone);
                    if (stoneTicks) {
                        for (int i = 0; i < height; ++i) {
                            this.tick(cells, at + i);
                        }
                    }
                }
            }
            this.written(cells, column, y, y + height - 1);
        }
        final byte[] row = this.row;
        final byte[] ids = this.rowIds;
        for (long left = work.all() & ~work.solid[column]; left != 0L; left &= left - 1L) {
            final int c = Long.numberOfTrailingZeros(left);
            final int y0 = work.slab.minY + c * cellY;
            if ((work.walls[column] >>> c & 1L) != 0L) {
                this.wet(cells, work.blocks(column, c, false), x0, y0, z0, xz, cellY, ticking, stoneTicks, fluid);
                this.written(cells, column, y0, y0 + cellY - 1);
                continue;
            }
            if (this.water == null || y0 > this.water.skipAbove()) {
                for (int y = 0; y < cellY; ++y) {
                    row[y] = (byte)this.world.global(y0 + y);
                }
            } else {
                this.water.cell(this.minX + x0, y0, this.minZ + z0, xz, cellY, row);
            }
            int any = 0;
            boolean ticks = stoneTicks;
            for (int y = 0; y < cellY; ++y) {
                ids[y] = (byte)this.world.fluids[row[y]];
                any |= ids[y];
                ticks |= ticking[row[y]];
            }
            final boolean open = (work.open[column] >>> c & 1L) != 0L;
            if (open && any == 0) {
                continue;
            }
            this.written(cells, column, y0, y0 + cellY - 1);
            final float[] density = open ? null : work.blocks(column, c, true);
            for (int z = 0, i = 0; z < xz; ++z) {
                for (int x = 0; x < xz; ++x, i += cellY) {
                    final int at = cells.at(x0 + x, y0, z0 + z);
                    if (open) {
                        System.arraycopy(ids, 0, cells.ids, at, cellY);
                    } else {
                        for (int y = 0; y < cellY; ++y) {
                            cells.ids[at + y] = density[i + y] > 0.0F ? stone : ids[y];
                        }
                    }
                    if (ticks) {
                        for (int y = 0; y < cellY; ++y) {
                            if (density != null && density[i + y] > 0.0F ? stoneTicks : ticking[row[y]]) {
                                this.tick(cells, at + y);
                            }
                        }
                    }
                }
            }
        }
    }

    /** A cell where the fluid may change from block to block. */
    private void wet(final Cells cells, final float[] density, final int x0, final int y0, final int z0, final int xz, final int cellY, final boolean[] ticking, final boolean stoneTicks,
                     final boolean[] fluid) {
        if (this.world.paperWater) {
            this.paper(cells, density, x0, y0, z0, xz, cellY);
            return;
        }
        final Water water = this.water;
        final int blockX = this.minX + x0;
        final int blockZ = this.minZ + z0;
        // the points that a block asks change at the borders of a grid that is not that of the cells
        for (int fromY = 0; fromY < cellY; ) {
            final int toY = Math.min(cellY, Math.floorDiv(y0 + fromY + 1, 12) * 12 + 11 - y0);
            for (int fromZ = 0; fromZ < xz; ) {
                final int toZ = Math.min(xz, ((blockZ + fromZ - 5 >> 4) + 1 << 4) + 5 - blockZ);
                for (int fromX = 0; fromX < xz; ) {
                    final int toX = Math.min(xz, ((blockX + fromX - 5 >> 4) + 1 << 4) + 5 - blockX);
                    water.box(blockX + fromX, y0 + fromY, blockZ + fromZ, blockX + toX - 1, y0 + toY - 1, blockZ + toZ - 1);
                    for (int z = fromZ; z < toZ; ++z) {
                        for (int x = fromX; x < toX; ++x) {
                            final int at = cells.at(x0 + x, y0, z0 + z);
                            final int i = (z * xz + x) * cellY;
                            for (int y = fromY; y < toY; ++y) {
                                final float value = density[i + y];
                                final int found = value > 0.0F ? -1 : water.fluid(blockX + x, y0 + y, blockZ + z, value, true);
                                if (found < 0) {
                                    cells.ids[at + y] = (byte)this.world.stone;
                                    if (stoneTicks) {
                                        this.tick(cells, at + y);
                                    }
                                } else {
                                    cells.ids[at + y] = (byte)this.world.fluids[found];
                                    if (ticking[found]) {
                                        this.tick(cells, at + y);
                                    }
                                    if (fluid[found] && water.shouldScheduleFluidUpdate()) {
                                        this.mark(cells, at + y);
                                    }
                                }
                            }
                        }
                    }
                    fromX = toX;
                }
                fromZ = toZ;
            }
            fromY = toY;
        }
    }

    /** With Paper's aquifer, block by block. */
    private void paper(final Cells cells, final float[] density, final int x0, final int y0, final int z0, final int xz, final int cellY) {
        final Aquifer aquifer = this.noiseChunk.aquifer();
        for (int z = 0, i = 0; z < xz; ++z) {
            for (int x = 0; x < xz; ++x) {
                final int at = cells.at(x0 + x, y0, z0 + z);
                for (int y = 0; y < cellY; ++y, ++i) {
                    final BlockState found = aquifer.computeSubstance(this.minX + x0 + x, y0 + y, this.minZ + z0 + z, density[i]);
                    final int id = found == null ? this.world.stone : cells.id(found);
                    final int kind = cells.kind(id);
                    cells.ids[at + y] = (byte)id;
                    if ((kind & Cells.TICKS) != 0) {
                        this.tick(cells, at + y);
                    }
                    if ((kind & Cells.FLUID) != 0 && aquifer.shouldScheduleFluidUpdate()) {
                        this.mark(cells, at + y);
                    }
                }
            }
        }
    }

    private void written(final Cells cells, final int column, final int fromY, final int toY) {
        cells.changed(fromY, toY);
        this.tops[column] = Math.max(this.tops[column], toY - cells.minY + 1);
    }

    private static int place(final Cells cells, final int at) {
        final int column = at / cells.height;
        return column * cells.height + cells.height - 1 - (at - column * cells.height);
    }

    private void tick(final Cells cells, final int at) {
        final int place = place(cells, at);
        this.ticks[place >> 6] |= 1L << place;
        this.anyTicks = true;
    }

    private void mark(final Cells cells, final int at) {
        final int place = place(cells, at);
        this.marks[place >> 6] |= 1L << place;
        this.anyMarks = true;
    }

    private void heights(final Cells cells) {
        final int xz = this.world.density.cellXz;
        for (int z = 0; z < 16; ++z) {
            for (int x = 0; x < 16; ++x) {
                final int base = cells.at(x, cells.minY, z);
                int up = this.tops[z / xz * this.world.density.across + x / xz];
                while (up > 0 && (cells.kinds[cells.ids[base + up - 1] & 255] & Cells.NOT_AIR) == 0) {
                    --up;
                }
                cells.surface[z << 4 | x] = up;
                while (up > 0 && (cells.kinds[cells.ids[base + up - 1] & 255] & Cells.FLOOR) == 0) {
                    --up;
                }
                cells.floor[z << 4 | x] = up;
            }
        }
    }

    /** The list of the ticking blocks and the marks for fluids get their entries in the order in which doFill sets the blocks. */
    private void order(final Terrain terrain, final Cells cells) {
        final int height = cells.height;
        if (this.anyTicks) {
            for (int i = 0; i < this.ticks.length; ++i) {
                for (long left = this.ticks[i]; left != 0L; left &= left - 1L) {
                    final int place = i << 6 | Long.numberOfTrailingZeros(left);
                    final int column = place / height;
                    cells.ticks(column & 15, cells.minY + height - 1 - (place - column * height), column >> 4);
                }
                this.ticks[i] = 0L;
            }
        }
        if (this.anyMarks) {
            final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
            for (int i = 0; i < this.marks.length; ++i) {
                for (long left = this.marks[i]; left != 0L; left &= left - 1L) {
                    final int place = i << 6 | Long.numberOfTrailingZeros(left);
                    final int column = place / height;
                    terrain.chunk.markPosForPostProcessing(position.set(this.minX + (column & 15), cells.minY + height - 1 - (place - column * height), this.minZ + (column >> 4)));
                }
                this.marks[i] = 0L;
            }
        }
    }

    // ---- questions about the chunk

    @Override
    public int surfaceLevel(final int x, final int z) {
        if (!this.surfaceKnown) {
            this.surfaceLevels();
            this.surfaceKnown = true;
        }
        return this.surface[z << 4 | x];
    }

    private void surfaceLevels() {
        final int cell = this.world.levelCell;
        if (cell == 0) {
            Arrays.fill(this.surface, this.world.levelConstant);
        } else if (cell < 0) { // as MaterialRuleContext.getMinSurfaceLevel
            final DensityVolume all = this.noiseChunk.volume();
            final DensityVolume volume = new DensityVolume(16, 1, 16, all.minBlockX(), 0, all.minBlockZ());
            final DensityBuffer levels = DensityBuffer.createUnpooled(volume.size());
            this.noiseChunk.cachingSamplers().get(this.settings.noiseRouter().chunkSurfaceLevel()).sampleVolume(levels, volume);
            for (int i = 0; i < 256; ++i) {
                this.surface[i] = Mth.floor(levels.get(i));
            }
        } else { // InterpolatedFunction at the height 0
            final float part = 1.0F / cell;
            for (int cellZ = 0; cellZ < 16; cellZ += cell) {
                for (int cellX = 0; cellX < 16; cellX += cell) {
                    final int quartX = this.minX + cellX >> 2;
                    final int quartZ = this.minZ + cellZ >> 2;
                    final float v00 = this.world.level(quartX, quartZ, this.rows, this.points);
                    final float v10 = this.world.level(quartX + (cell >> 2), quartZ, this.rows, this.points);
                    final float v01 = this.world.level(quartX, quartZ + (cell >> 2), this.rows, this.points);
                    final float v11 = this.world.level(quartX + (cell >> 2), quartZ + (cell >> 2), this.rows, this.points);
                    for (int z = 0; z < cell; ++z) {
                        final float v0 = Bounds.lerp(z * part, v00, v01);
                        final float v1 = Bounds.lerp(z * part, v10, v11);
                        for (int x = 0; x < cell; ++x) {
                            this.surface[cellZ + z << 4 | cellX + x] = Mth.floor(Bounds.lerp(x * part, v0, v1));
                        }
                    }
                }
            }
        }
    }

    @Override
    public Aquifer aquifer() {
        return this.water != null ? this.water : this.noiseChunk.aquifer();
    }

    @Override
    public BlockValues values(final DensityFunction function) {
        final Program program = this.world.ore(function);
        if (program == null) {
            return this.paperValues(function);
        }
        final Work[] works = this.ores.computeIfAbsent(program, this::works);
        for (final Work work : works) {
            work.begin(this.minX, this.minZ, this.rows, null);
            work.take();
            work.decide(0, work.solid.length, work.all());
        }
        final int minY = this.world.minY;
        final int height = this.world.height;
        final int cellY = program.cellY;
        final int slab = works[0].slab.cells * cellY;
        return new BlockValues() {
            @Override
            public boolean some(final int x, final int z, final int fromY, final int toY) {
                final int column = z / program.cellXz * program.across + x / program.cellXz;
                for (int y = Math.max(fromY - minY, 0), end = Math.min(toY - minY, height - 1); y <= end; y = (y / cellY + 1) * cellY) {
                    final Work work = works[y / slab];
                    if ((work.open[column] >>> y % slab / cellY & 1L) == 0L) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public float at(final int x, final int y, final int z) {
                final int up = y - minY;
                return works[up / slab].at(x, up % slab, z);
            }
        };
    }

    /** Block by block from the volume of the chunk, as MaterialRuleContext.getDensitiesInChunk. */
    private BlockValues paperValues(final DensityFunction function) {
        final DensityVolume volume = this.noiseChunk.volume();
        final DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
        this.noiseChunk.cachingSamplers().get(function).sampleVolume(buffer, volume);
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

    // ---- places without a chunk

    private void beginColumn(final int x, final int z) {
        this.begin(x >> 4 << 4, z >> 4 << 4);
        if (this.water != null) {
            this.water.begin(this.rows, x, z, x, z);
        }
        for (final Work work : this.density) {
            work.begin(this.minX, this.minZ, this.rows, null);
        }
    }

    /** The fluids at the heights of a cell in one column go to row. False if there may be walls or the density decides. */
    private boolean fluids(final int x, final int y0, final int z, final int cellY) {
        if (this.water != null && y0 <= this.water.skipAbove()) {
            return this.water.cell(x, y0, z, 1, cellY, this.row);
        }
        for (int y = 0; y < cellY; ++y) {
            this.row[y] = (byte)this.world.global(y0 + y);
        }
        return true;
    }

    /** From above: only cells down to the one with the answer are looked at. */
    int baseHeight(final int x, final int z, final Predicate<BlockState> stop) {
        this.beginColumn(x, z);
        final boolean stone = stop.test(this.world.stoneState);
        final boolean[] fluids = new boolean[3];
        for (int i = 0; i < 3; ++i) {
            fluids[i] = stop.test(this.world.fluidStates[i]);
        }
        final Program program = this.world.density;
        final int cellY = program.cellY;
        final int column = (z & 15) / program.cellXz * program.across + (x & 15) / program.cellXz;
        final int first = ((z & 15) % program.cellXz * program.cellXz + (x & 15) % program.cellXz) * cellY;
        for (int slab = this.density.length - 1; slab >= 0; --slab) {
            final Work work = this.density[slab];
            long rest = work.all();
            work.peek(column);
            while (rest != 0L) {
                // a cell that is open for certain costs nothing, of the others some are decided at once
                final long undecided = rest & ~work.open[column] & ~work.solid[column];
                final int highest = 63 - Long.numberOfLeadingZeros(rest);
                if ((undecided >>> highest & 1L) != 0L) {
                    work.decide(column, column + 1, undecided & -1L << Math.max(0, highest - 2));
                }
                rest &= ~(1L << highest);
                final int y0 = work.slab.minY + highest * cellY;
                final boolean solid = (work.solid[column] >>> highest & 1L) != 0L;
                if (solid) {
                    if (stone) {
                        return y0 + cellY;
                    }
                    continue;
                }
                final boolean open = (work.open[column] >>> highest & 1L) != 0L;
                final boolean simple = this.fluids(x, y0, z, cellY);
                if (open && simple) {
                    boolean any = false;
                    for (int y = 0; y < cellY; ++y) {
                        any |= fluids[this.row[y]];
                    }
                    if (!any) {
                        continue;
                    }
                }
                final float[] density = open && simple ? null : work.blocks(column, highest, simple);
                for (int y = cellY - 1; y >= 0; --y) {
                    final float value = density == null ? 0.0F : density[first + y];
                    final int fluid = value > 0.0F ? -1 : simple ? this.row[y] : this.water.fluid(x, y0 + y, z, value, false);
                    if (fluid < 0 ? stone : fluids[fluid]) {
                        return y0 + y + 1;
                    }
                }
            }
        }
        return NoiseStep.NONE;
    }

    void baseColumn(final int x, final int z, final BlockState[] out) {
        this.beginColumn(x, z);
        final Program program = this.world.density;
        final int cellY = program.cellY;
        final int column = (z & 15) / program.cellXz * program.across + (x & 15) / program.cellXz;
        final int first = ((z & 15) % program.cellXz * program.cellXz + (x & 15) % program.cellXz) * cellY;
        for (final Work work : this.density) {
            work.decide(column, column + 1, work.all());
            for (int c = 0; c < work.slab.cells; ++c) {
                final int y0 = work.slab.minY + c * cellY;
                final boolean solid = (work.solid[column] >>> c & 1L) != 0L;
                final boolean open = (work.open[column] >>> c & 1L) != 0L;
                final boolean simple = solid || this.fluids(x, y0, z, cellY);
                final float[] density = solid || open && simple ? null : work.blocks(column, c, simple);
                for (int y = 0; y < cellY; ++y) {
                    final float value = density == null ? solid ? 1.0F : 0.0F : density[first + y];
                    final int fluid = value > 0.0F ? -1 : simple ? this.row[y] : this.water.fluid(x, y0 + y, z, value, false);
                    out[y0 + y - this.world.minY] = fluid < 0 ? this.world.stoneState : this.world.fluidStates[fluid];
                }
            }
        }
    }
}
