package weft.worldgen.compile;

import java.util.Arrays;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.jspecify.annotations.Nullable;

/**
 * The fluids below the ground: {@code Aquifer.NoiseBasedAquifer}, for whole cells where that is possible. A block takes its fluid from the nearest of the points that are strewn over the
 * world, one per 16x12x16 blocks, and between points with different fluids there may be a wall of stone. In a cell where all points that can matter say the same there is no wall, and the
 * density of its blocks is of no interest.
 *
 * <p>The points and their fluids only depend on the place, so neighbour chunks share them. One object per thread; {@link Shared} is what a world has once.</p>
 */
final class Water implements Aquifer {

    /** A point: its fluid reaches up to a height. The numbers of the fluids: 0 the fluid of the world, 1 lava, 2 none. */
    record Status(int level, int fluid) {
    }

    /** All points of 16x16 blocks, from below. */
    private static final class Column {

        final int gridX;
        final int gridZ;
        final int[] x;
        final int[] y;
        final int[] z;
        final @Nullable Status[] status; // the same whoever computes it

        Column(final Shared shared, final int gridX, final int gridZ) {
            this.gridX = gridX;
            this.gridZ = gridZ;
            this.x = new int[shared.gridHeight];
            this.y = new int[shared.gridHeight];
            this.z = new int[shared.gridHeight];
            this.status = new Status[shared.gridHeight];
            for (int i = 0; i < shared.gridHeight; ++i) {
                final RandomSource random = shared.random.at(gridX, shared.minGridY + i, gridZ);
                this.x[i] = (gridX << 4) + random.nextInt(10);
                this.y[i] = (shared.minGridY + i) * 12 + random.nextInt(9);
                this.z[i] = (gridZ << 4) + random.nextInt(10);
            }
        }
    }

    static final class Shared {

        private static final int BITS = 6;

        final int minGridY;
        final int gridHeight;
        final int seaLevel;
        final int lavaBelow; // the global lava
        final BlockState[] states;
        final boolean[] water = new boolean[3];
        final boolean[] lava = new boolean[3];
        final boolean[] air = new boolean[3];
        final Status lavaStatus;
        final Status seaStatus;
        final PositionalRandomFactory random;
        final Node barrier;
        final Node floodedness;
        final Node spread;
        final Node lavaNoise;
        final Node exclusion;
        /** Blocks above the highest fluid from which on no wall can be. */
        final int dry;
        final int group;
        /** Where the level of the surface is in the table of the columns, or -1 if it is constantLevel everywhere. */
        int levelPlace = -1;
        int constantLevel;
        private final Column[] table;

        Shared(final Aquifer.Config config, final Reader reader, final PositionalRandomFactory random, final BlockState defaultFluid, final int seaLevel, final int minY, final int height, final int group,
               final boolean keep) {
            this.barrier = single(reader.read(config.barrierNoise()));
            this.floodedness = single(reader.read(config.fluidLevelFloodednessNoise()));
            this.spread = single(reader.read(config.fluidLevelSpreadNoise()));
            this.lavaNoise = single(reader.read(config.lavaNoise()));
            this.exclusion = single(reader.read(config.exclusion()));
            this.random = random;
            this.minGridY = Math.floorDiv(minY + 1, 12) - 1;
            this.gridHeight = Math.floorDiv(minY + height - 1 + 1, 12) + 1 - this.minGridY + 1;
            this.seaLevel = seaLevel;
            this.lavaBelow = Math.min(-54, seaLevel);
            final BlockState lava = Blocks.LAVA.defaultBlockState();
            this.states = new BlockState[] {defaultFluid, lava, Blocks.AIR.defaultBlockState()};
            for (int i = 0; i < 3; ++i) {
                this.water[i] = this.states[i].is(Blocks.WATER);
                this.lava[i] = this.states[i].is(Blocks.LAVA);
                this.air[i] = this.states[i].isAir();
            }
            this.lavaStatus = new Status(-54, defaultFluid == lava ? 0 : 1);
            this.seaStatus = new Status(seaLevel, 0);
            this.dry = Mth.ceil(2.5F * Math.min(2.0F, Math.max(0.0F, this.barrier.hi))) + 1;
            this.group = group;
            this.table = keep ? new Column[1 << 2 * BITS] : new Column[0];
        }

        /** These functions are asked block by block, as Paper does. */
        private static Node single(final Node node) {
            if (interpolated(node)) {
                throw new Node.Unknown("an interpolated function for the fluids");
            }
            return node;
        }

        private static boolean interpolated(final Node node) {
            if (node.op == Node.Op.INTERPOLATED || node.op == Node.Op.BEARD) {
                return true;
            }
            for (final Node input : node.in) {
                if (interpolated(input)) {
                    return true;
                }
            }
            return false;
        }

        private Column column(final int gridX, final int gridZ) {
            if (this.table.length == 0) {
                return new Column(this, gridX, gridZ);
            }
            final int mask = (1 << BITS) - 1;
            final int place = (gridZ & mask) << BITS | gridX & mask;
            Column column = this.table[place];
            if (column == null || column.gridX != gridX || column.gridZ != gridZ) {
                column = new Column(this, gridX, gridZ);
                this.table[place] = column;
            }
            return column;
        }

        Status global(final int y) {
            return y < this.lavaBelow ? this.lavaStatus : this.seaStatus;
        }
    }

    /** The answer of {@link #cell}: the fluid changes from block to block or there may be walls. */
    static final int UNEVEN = -1;

    private static final double FLOW = similarity(10 * 10, 12 * 12);
    private static final int[][] OFFSETS = {{0, 0}, {-2, -1}, {-1, -1}, {0, -1}, {1, -1}, {-3, 0}, {-2, 0}, {-1, 0}, {1, 0}, {-2, 1}, {-1, 1}, {0, 1}, {1, 1}};

    private final Shared shared;
    private final Points points;
    private Rows rows;
    private int skipAbove;
    private int minGridX;
    private int minGridZ;
    private int columnsX;
    private int columnsZ;
    private Column[] columns = new Column[0];
    private boolean flows;

    // the points that matter for a box of blocks, in the order in which Paper looks at them
    private final Column[] nearColumn = new Column[12];
    private final int[] nearIndex = new int[12];
    private int near;

    // of the last question
    private int blockX;
    private int blockY;
    private int blockZ;
    private double noise;
    private boolean noiseKnown;

    Water(final Shared shared, final Points points) {
        this.shared = shared;
        this.points = points;
    }

    /** For the blocks between two corners, both included, at all heights. */
    void begin(final Rows rows, final int minX, final int minZ, final int maxX, final int maxZ) {
        this.rows = rows;
        this.minGridX = minX - 5 >> 4;
        this.minGridZ = minZ - 5 >> 4;
        final int maxGridX = (maxX - 5 >> 4) + 1;
        final int maxGridZ = (maxZ - 5 >> 4) + 1;
        this.columnsX = maxGridX - this.minGridX + 1;
        this.columnsZ = maxGridZ - this.minGridZ + 1;
        if (this.columns.length != this.columnsX * this.columnsZ) {
            this.columns = new Column[this.columnsX * this.columnsZ];
        } else {
            Arrays.fill(this.columns, null);
        }
        int most = Integer.MIN_VALUE;
        for (int z = this.minGridZ << 4 >> 2; z <= (maxGridZ << 4) + 9 >> 2; ++z) {
            for (int x = this.minGridX << 4 >> 2; x <= (maxGridX << 4) + 9 >> 2; ++x) {
                most = Math.max(most, this.level(x, z));
            }
        }
        this.skipAbove = (Math.floorDiv(most + 8 + 12, 12) + 1) * 12 + 11 - 1;
        this.flows = false;
    }

    private int level(final int quartX, final int quartZ) {
        return this.shared.levelPlace < 0 ? this.shared.constantLevel : this.rows.floor(quartX, quartZ, this.shared.group, this.shared.levelPlace, this.points);
    }

    void end() {
        this.rows = null;
        Arrays.fill(this.columns, null);
        Arrays.fill(this.nearColumn, null);
    }

    private Column column(final int gridX, final int gridZ) {
        final int place = (gridZ - this.minGridZ) * this.columnsX + gridX - this.minGridX;
        Column column = this.columns[place];
        if (column == null) {
            column = this.shared.column(gridX, gridZ);
            this.columns[place] = column;
        }
        return column;
    }

    // ---- whole cells

    /**
     * Looks at a box of blocks that are not solid ground, all or some of them. If at each height all of them have the same fluid, and no wall and no flowing fluid is possible, the numbers of
     * the fluids go to out, one per height.
     */
    boolean cell(final int x0, final int y0, final int z0, final int xz, final int height, final byte[] out) {
        if (this.shared.lava[0]) {
            return false; // a world of lava has other rules above -54
        }
        int y = y0;
        final int end = y0 + height;
        while (y < end) {
            // up to where the same points are asked
            int to = Math.min(end, Math.floorDiv(y + 1, 12) * 12 + 11);
            if (y > this.skipAbove || y < this.shared.lavaBelow) {
                to = y > this.skipAbove ? end : Math.min(end, this.shared.lavaBelow);
                for (; y < to; ++y) {
                    final Status status = this.shared.global(y);
                    out[y - y0] = (byte)(y < status.level ? status.fluid : 2);
                }
                continue;
            }
            to = Math.min(to, this.skipAbove + 1);
            boolean first = true;
            Status all = null;
            for (int z = z0; z < z0 + xz; ) {
                final int toZ = Math.min(z0 + xz, ((z - 5 >> 4) + 1 << 4) + 5);
                for (int x = x0; x < x0 + xz; ) {
                    final int toX = Math.min(x0 + xz, ((x - 5 >> 4) + 1 << 4) + 5);
                    this.near(x, y, z, toX - 1, to - 1, toZ - 1);
                    int most = Integer.MIN_VALUE;
                    int least = Integer.MAX_VALUE;
                    boolean same = true;
                    Status one = null;
                    for (int i = 0; i < this.near; ++i) {
                        final Status status = this.status(this.nearColumn[i], this.nearIndex[i]);
                        same &= one == null || one.equals(status);
                        one = status;
                        most = Math.max(most, status.level);
                        least = Math.min(least, status.level);
                    }
                    if (!same && least > -FAR && most < FAR && y >= most + this.shared.dry) {
                        one = NONE; // air on both sides, and what is between them has no pressure
                    } else if (!same || y == this.shared.lavaBelow && this.shared.water[y < one.level ? one.fluid : 2]) {
                        return false; // water above lava flows
                    }
                    if (first) {
                        all = one;
                        first = false;
                    } else if (!sameFluid(all, one, y, to)) {
                        return false;
                    }
                    x = toX;
                }
                z = toZ;
            }
            for (; y < to; ++y) {
                out[y - y0] = (byte)(y < all.level ? all.fluid : 2);
            }
        }
        return true;
    }

    /** The game adds two levels as int. Beyond this the sum may be anywhere, and so may a wall. Only numbers that nobody would use bring such levels. */
    private static final int FAR = 1 << 30;
    private static final Status NONE = new Status(Integer.MIN_VALUE, 2);

    private static boolean sameFluid(final Status a, final Status b, final int from, final int to) {
        return a.equals(b) || Math.max(a.level, b.level) <= from || a.fluid == b.fluid && Math.min(a.level, b.level) >= to;
    }

    /**
     * Collects the points that a block of a box may ask: its four nearest ones, as far as they can have an influence. The box lies between borders of the grid, so all of its blocks ask the
     * same 12 points. A point does not matter if everywhere in the box another one is nearer by more than 68: that is a similarity too small for a wall or a flow with the nearest (44),
     * and also with a second one that is at most 24 further away. How much nearer one of two points is changes evenly along each axis, so the least is at one of the corners.
     */
    private void near(final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        final int gridX = minX - 5 >> 4;
        final int gridZ = minZ - 5 >> 4;
        final int first = Math.floorDiv(minY + 1, 12) - 1 - this.shared.minGridY;
        int best = Integer.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        for (int i = 0; i < 12; ++i) {
            final Column column = this.column(gridX + i / 6, gridZ + (i & 1));
            final int at = first + i % 6 / 2;
            this.nearColumn[i] = column;
            this.nearIndex[i] = at;
            final int dx = 2 * column.x[at] - minX - maxX;
            final int dy = 2 * column.y[at] - minY - maxY;
            final int dz = 2 * column.z[at] - minZ - maxZ;
            final int distance = dx * dx + dy * dy + dz * dz;
            if (distance < best) {
                best = distance;
                bestX = column.x[at];
                bestY = column.y[at];
                bestZ = column.z[at];
            }
        }
        this.near = 0;
        for (int i = 0; i < 12; ++i) {
            final Column column = this.nearColumn[i];
            final int at = this.nearIndex[i];
            if (further(column.x[at], bestX, minX, maxX) + further(column.y[at], bestY, minY, maxY) + further(column.z[at], bestZ, minZ, maxZ) <= 68) {
                this.nearColumn[this.near] = column;
                this.nearIndex[this.near++] = at;
            }
        }
    }

    /** The least of (p - a)^2 - (p - b)^2 for p from min to max. */
    private static int further(final int a, final int b, final int min, final int max) {
        return Math.min((min - a) * (min - a) - (min - b) * (min - b), (max - a) * (max - a) - (max - b) * (max - b));
    }

    /** Selects the points for some blocks that all ask the same ones: x, y and z stay between borders of the grid. */
    void box(final int minX, final int minY, final int minZ, final int maxX, final int maxY, final int maxZ) {
        this.near(minX, minY, minZ, maxX, maxY, maxZ);
    }

    int skipAbove() {
        return this.skipAbove;
    }

    // ---- blocks

    @Override
    public @Nullable BlockState computeSubstance(final int x, final int y, final int z, final double density) {
        if (density > 0.0) {
            this.flows = false;
            return null;
        }
        final int fluid = this.fluid(x, y, z, density, false);
        if (fluid < 0) {
            this.flows = false;
            return null;
        }
        return this.shared.states[fluid];
    }

    @Override
    public boolean shouldScheduleFluidUpdate() {
        return this.flows;
    }

    /**
     * The number of the fluid of a block whose density is not above 0, or -1 for stone.
     *
     * @param selected the points were selected by {@link #box}
     */
    int fluid(final int x, final int y, final int z, final double density, final boolean selected) {
        this.flows = false;
        final Status global = this.shared.global(y);
        if (y > this.skipAbove) {
            return y < global.level ? global.fluid : 2;
        }
        if (y < global.level && this.shared.lava[global.fluid]) {
            return this.shared.lavaStatus.fluid;
        }
        if (!selected) {
            this.near(x, y, z, x, y, z);
        }
        int distance1 = Integer.MAX_VALUE;
        int distance2 = Integer.MAX_VALUE;
        int distance3 = Integer.MAX_VALUE;
        int distance4 = Integer.MAX_VALUE;
        int closest1 = 0;
        int closest2 = 0;
        int closest3 = 0;
        int closest4 = 0;
        for (int i = 0; i < this.near; ++i) {
            final Column column = this.nearColumn[i];
            final int at = this.nearIndex[i];
            final int dx = column.x[at] - x;
            final int dy = column.y[at] - y;
            final int dz = column.z[at] - z;
            final int distance = dx * dx + dy * dy + dz * dz;
            if (distance1 >= distance) {
                closest4 = closest3;
                closest3 = closest2;
                closest2 = closest1;
                closest1 = i;
                distance4 = distance3;
                distance3 = distance2;
                distance2 = distance1;
                distance1 = distance;
            } else if (distance2 >= distance) {
                closest4 = closest3;
                closest3 = closest2;
                closest2 = i;
                distance4 = distance3;
                distance3 = distance2;
                distance2 = distance;
            } else if (distance3 >= distance) {
                closest4 = closest3;
                closest3 = i;
                distance4 = distance3;
                distance3 = distance;
            } else if (distance4 >= distance) {
                closest4 = i;
                distance4 = distance;
            }
        }
        // a point that was left out is too far away for everything below
        final Status status1 = this.status(closest1);
        final double similarity12 = similarity(distance1, distance2);
        final int fluid = y < status1.level ? status1.fluid : 2;
        if (similarity12 <= 0.0) {
            this.flows = similarity12 >= FLOW && !status1.equals(this.status(closest2));
            return fluid;
        }
        if (this.shared.water[fluid]) {
            final Status below = this.shared.global(y - 1);
            if (y - 1 < below.level && this.shared.lava[below.fluid]) {
                this.flows = true;
                return fluid;
            }
        }
        this.blockX = x;
        this.blockY = y;
        this.blockZ = z;
        this.noiseKnown = false;
        final Status status2 = this.status(closest2);
        if (density + similarity12 * this.pressure(status1, status2) > 0.0) {
            return -1;
        }
        final double similarity13 = similarity(distance1, distance3);
        final double similarity23 = similarity(distance2, distance3);
        final Status status3 = distance3 == Integer.MAX_VALUE ? status2 : this.status(closest3);
        if (similarity13 > 0.0 && density + similarity12 * similarity13 * this.pressure(status1, status3) > 0.0) {
            return -1;
        }
        if (similarity23 > 0.0 && density + similarity12 * similarity23 * this.pressure(status2, status3) > 0.0) {
            return -1;
        }
        this.flows = !status1.equals(status2) || similarity23 >= FLOW && !status2.equals(status3) || similarity13 >= FLOW && !status1.equals(status3)
            || similarity13 >= FLOW && similarity(distance1, distance4) >= FLOW && !status1.equals(this.status(closest4));
        return fluid;
    }

    private static double similarity(final int distance1, final int distance2) {
        return 1.0 - (distance2 - distance1) / 25.0;
    }

    /** {@code NoiseBasedAquifer.calculatePressure} */
    private double pressure(final Status a, final Status b) {
        final int y = this.blockY;
        final int fluidA = y < a.level ? a.fluid : 2;
        final int fluidB = y < b.level ? b.fluid : 2;
        if (this.shared.lava[fluidA] && this.shared.water[fluidB] || this.shared.water[fluidA] && this.shared.lava[fluidB]) {
            return 2.0;
        }
        final int difference = Math.abs(a.level - b.level);
        if (difference == 0) {
            return 0.0;
        }
        final double above = y + 0.5 - 0.5 * (a.level + b.level);
        final double inside = difference / 2.0 - Math.abs(above);
        final double gradient;
        if (above > 0.0) {
            gradient = inside > 0.0 ? inside / 1.5 : inside / 2.5;
        } else {
            final double center = 3.0 + inside;
            gradient = center > 0.0 ? center / 3.0 : center / 10.0;
        }
        double noise = 0.0;
        if (!(gradient < -2.0) && !(gradient > 2.0)) {
            if (!this.noiseKnown) {
                this.points.move(this.blockX, y, this.blockZ, true);
                this.noise = this.points.at(this.shared.barrier);
                this.noiseKnown = true;
            }
            noise = this.noise;
        }
        return 2.0 * (noise + gradient);
    }

    // ---- points

    private Status status(final int near) {
        return this.status(this.nearColumn[near], this.nearIndex[near]);
    }

    private Status status(final Column column, final int index) {
        Status status = column.status[index];
        if (status == null) {
            status = this.compute(column.x[index], column.y[index], column.z[index]);
            column.status[index] = status;
        }
        return status;
    }

    /** {@code NoiseBasedAquifer.computeFluid} */
    private Status compute(final int x, final int y, final int z) {
        final Status global = this.shared.global(y);
        int lowest = Integer.MAX_VALUE;
        boolean centerBelowFluid = false;
        for (final int[] offset : OFFSETS) {
            final int level = this.level(x + (offset[0] << 4) >> 2, z + (offset[1] << 4) >> 2);
            final int adjusted = level + 8;
            final boolean start = offset == OFFSETS[0];
            if (start && y - 12 > adjusted) {
                return global;
            }
            final boolean above = y + 12 > adjusted;
            if (above || start) {
                final Status atSurface = this.shared.global(adjusted);
                if (adjusted < atSurface.level && !this.shared.air[atSurface.fluid]) {
                    if (start) {
                        centerBelowFluid = true;
                    }
                    if (above) {
                        return atSurface;
                    }
                }
            }
            lowest = Math.min(lowest, level);
        }
        final int level = this.level(x, y, z, global, lowest, centerBelowFluid);
        return new Status(level, this.type(x, y, z, global, level));
    }

    private int level(final int x, final int y, final int z, final Status global, final int lowest, final boolean centerBelowFluid) {
        this.points.move(x, y, z, true);
        if (this.points.positive(this.shared.exclusion)) {
            return DimensionType.WAY_BELOW_MIN_Y;
        }
        final int below = lowest + 8 - y;
        final double factor = centerBelowFluid ? Mth.clampedMap((double)below, 0.0, 64.0, 1.0, 0.0) : 0.0;
        final double noise = Math.clamp((double)this.points.at(this.shared.floodedness), -1.0, 1.0);
        if (noise - Mth.map(factor, 1.0, 0.0, -0.3, 0.8) > 0.0) {
            return global.level;
        }
        if (noise - Mth.map(factor, 1.0, 0.0, -0.8, 0.4) > 0.0) {
            this.points.move(Math.floorDiv(x, 16), Math.floorDiv(y, 40), Math.floorDiv(z, 16), true);
            final double spread = this.points.at(this.shared.spread) * 10.0F;
            return Math.min(lowest, Math.floorDiv(y, 40) * 40 + 20 + Mth.quantize(spread, 3));
        }
        return DimensionType.WAY_BELOW_MIN_Y;
    }

    private int type(final int x, final int y, final int z, final Status global, final int level) {
        if (level <= -10 && level != DimensionType.WAY_BELOW_MIN_Y && global.fluid != this.shared.lavaStatus.fluid) {
            this.points.move(Math.floorDiv(x, 64), Math.floorDiv(y, 40), Math.floorDiv(z, 64), true);
            if (Math.abs((double)this.points.at(this.shared.lavaNoise)) > 0.3) {
                return this.shared.lavaStatus.fluid;
            }
        }
        return global.fluid;
    }

    static Identifier randomName() {
        return Identifier.withDefaultNamespace("aquifer");
    }
}
