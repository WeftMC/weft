package weft.worldgen.compile;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;
import weft.worldgen.Beards;
import weft.worldgen.BlockValues;
import weft.worldgen.Cells;
import weft.worldgen.NoiseStep;
import weft.worldgen.States;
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
    private int highest; // of the blocks of the noise, counted from the lowest height of the noise, -1 if there are none
    private final int[] surface = new int[256];
    private boolean surfaceKnown;
    private Rows rows;
    private int minX;
    private int minZ;
    private @Nullable NoiseChunk noiseChunk;
    private NoiseGeneratorSettings settings;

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

    void fill(final Terrain terrain, final Cells cells) {
        final Beards beards = terrain.beards();
        Arrays.fill(this.tops, 0);
        for (final Work work : this.density) {
            work.begin(this.minX, this.minZ, this.rows, beards);
            work.take();
            work.decide(0, work.solid.length, work.all());
            this.walls(work);
            for (int column = 0; column < work.solid.length; ++column) {
                this.column(cells, work, column);
            }
        }
        for (final Work work : this.density) {
            work.share();
        }
        this.heights(cells);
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
    private void column(final Cells cells, final Work work, final int column) {
        final Program program = work.program;
        final int xz = program.cellXz;
        final int cellY = program.cellY;
        final int x0 = column % program.across * xz;
        final int z0 = column / program.across * xz;
        for (long left = work.solid[column]; left != 0L; ) { // solid cells above each other in one go
            final int from = Long.numberOfTrailingZeros(left);
            final int to = from + Long.numberOfTrailingZeros(~(left >>> from));
            left &= -1L << to;
            final int y = work.slab.minY + from * cellY;
            final int height = (to - from) * cellY;
            for (int z = z0; z < z0 + xz; ++z) {
                for (int x = x0; x < x0 + xz; ++x) {
                    final int at = cells.at(x, y, z);
                    Arrays.fill(cells.ids, at, at + height, (byte)States.SOLID);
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
                this.wet(cells, work.blocks(column, c, false), x0, y0, z0, xz, cellY);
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
            for (int y = 0; y < cellY; ++y) {
                ids[y] = (byte)this.world.fluids[row[y]];
                any |= ids[y];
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
                            cells.ids[at + y] = density[i + y] > 0.0F ? (byte)States.SOLID : ids[y];
                        }
                    }
                }
            }
        }
    }

    /** A cell where the fluid may change from block to block. */
    private void wet(final Cells cells, final float[] density, final int x0, final int y0, final int z0, final int xz, final int cellY) {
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
                                    cells.ids[at + y] = (byte)States.SOLID;
                                } else {
                                    final int id = this.world.fluids[found];
                                    cells.ids[at + y] = (byte)id;
                                    if (id != 0 && water.shouldScheduleFluidUpdate()) {
                                        cells.update(at + y);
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
        final Aquifer aquifer = this.noiseChunk.weft$paperAquifer();
        for (int z = 0, i = 0; z < xz; ++z) {
            for (int x = 0; x < xz; ++x) {
                final int at = cells.at(x0 + x, y0, z0 + z);
                for (int y = 0; y < cellY; ++y, ++i) {
                    final BlockState found = aquifer.computeSubstance(this.minX + x0 + x, y0 + y, this.minZ + z0 + z, density[i]);
                    final int id = found == null ? States.SOLID : cells.id(found);
                    cells.ids[at + y] = (byte)id;
                    if (id > States.SOLID && aquifer.shouldScheduleFluidUpdate()) {
                        cells.update(at + y);
                    }
                }
            }
        }
    }

    private void written(final Cells cells, final int column, final int fromY, final int toY) {
        cells.changed(fromY, toY);
        this.tops[column] = Math.max(this.tops[column], toY - cells.minY + 1);
    }

    private void heights(final Cells cells) {
        final int xz = this.world.density.cellXz;
        final int lowest = this.world.minY - cells.minY;
        int highest = lowest;
        for (int z = 0; z < 16; ++z) {
            for (int x = 0; x < 16; ++x) {
                final int base = cells.at(x, cells.minY, z);
                int up = Math.max(this.tops[z / xz * this.world.density.across + x / xz], lowest);
                while (up > lowest && cells.ids[base + up - 1] == 0) {
                    --up;
                }
                cells.surface[z << 4 | x] = up;
                highest = Math.max(highest, up);
            }
        }
        this.highest = highest - lowest - 1;
    }

    @Override
    public int highest() {
        return this.highest;
    }

    @Override
    public boolean flows(final Cells cells, final int x, final int z) {
        final int up = Math.max(cells.surface[z << 4 | x] + cells.minY - this.world.minY - 1, 0);
        final int height = this.world.density.slabs[0].cells * this.world.density.cellY;
        final Aquifer aquifer = this.aquifer();
        aquifer.computeSubstance(this.minX + x, this.world.minY + up, this.minZ + z, this.density[up / height].at(x, up % height, z));
        return aquifer.shouldScheduleFluidUpdate();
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
                this.surface[i] = Mth.floor(levels.get(volume.indexUnchecked(i & 15, 0, i >> 4)));
            }
        } else { // PolymorphicUpscaler for a volume of the height 1 at 0, where a cell begins
            final float part = 1.0F / cell;
            for (int cellZ = 0; cellZ < 16; cellZ += cell) {
                for (int cellX = 0; cellX < 16; cellX += cell) {
                    final int quartX = this.minX + cellX >> 2;
                    final int quartZ = this.minZ + cellZ >> 2;
                    final float v00 = this.world.level(quartX, quartZ, this.rows, this.points);
                    final float v10 = this.world.level(quartX + (cell >> 2), quartZ, this.rows, this.points);
                    final float v01 = this.world.level(quartX, quartZ + (cell >> 2), this.rows, this.points);
                    final float v11 = this.world.level(quartX + (cell >> 2), quartZ + (cell >> 2), this.rows, this.points);
                    for (int x = 0; x < cell; ++x) {
                        final float x1 = (float)x / cell;
                        final float x0 = 1.0F - x1;
                        final boolean alongX = this.world.levelAlongX; // else the game asks at 0
                        final float v0 = alongX ? x0 * v00 + x1 * v10 : v00;
                        final float step = ((alongX ? x0 * v01 + x1 * v11 : v01) - v0) * part;
                        for (int z = 0; z < cell; ++z) {
                            this.surface[cellZ + z << 4 | cellX + x] = Mth.floor(v0 + step * z);
                        }
                    }
                }
            }
        }
    }

    @Override
    public Aquifer aquifer() {
        return this.water != null ? this.water : this.noiseChunk.weft$paperAquifer();
    }

    @Override
    public BlockValues values(final DensityFunction function) {
        final Program program = this.world.ore(function);
        if (program == null || this.highest <= 0) { // a volume of the height 1 is interpolated in another way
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

    private BlockValues paperValues(final DensityFunction function) {
        final DensityVolume all = this.noiseChunk.volume();
        return BlockValues.ofPaper(this.noiseChunk.cachingSamplers().get(function), function, new DensityVolume(16, Math.max(this.highest + 1, 1), 16, all.minBlockX(), all.minBlockY(), all.minBlockZ()));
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
    int baseHeight(final int x, final int z, final boolean solid) {
        this.beginColumn(x, z);
        final boolean[] fluids = new boolean[3];
        for (int i = 0; i < 3; ++i) {
            fluids[i] = !solid && this.world.fluids[i] != 0;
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
                if ((work.solid[column] >>> highest & 1L) != 0L) {
                    return y0 + cellY;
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
                    if (fluid < 0 || fluids[fluid]) {
                        return y0 + y + 1;
                    }
                }
            }
        }
        return NoiseStep.NONE;
    }

    void baseColumn(final int x, final int z, final NoiseColumn out) {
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
                    if (fluid < 0) {
                        out.setSolid(y0 + y);
                    } else if (this.world.fluids[fluid] != 0) {
                        out.setFluid(y0 + y, this.world.fluidStates[fluid]);
                    }
                }
            }
        }
    }
}
