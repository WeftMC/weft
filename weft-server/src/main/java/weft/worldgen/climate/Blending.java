package weft.worldgen.climate;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.jspecify.annotations.Nullable;
import weft.Switch;

/**
 * What {@code Blender} asks about the chunks of an old world near a new one: each question looks at every value of all of them. Here the values lie in arrays, in the order of Paper's hash
 * map (sums of doubles and equally near biomes depend on it), and what does not change with the height is found once per column.
 *
 * <p>Cells are 4 blocks wide and distances between them are roots of whole numbers, so distances and weights come from tables. The columns that were found are records without anything that
 * changes, so it does not matter if another thread asks.</p>
 */
public final class Blending {

    public static final Switch SWITCH = Switch.of("gen.blend", true);
    private static final int REACH = 27; // Blender.HEIGHT_BLENDING_RANGE_CELLS
    private static final int FAR = REACH * REACH;
    private static final double[] DISTANCE = new double[FAR + 1];
    private static final double[] WEIGHT = new double[FAR + 1];
    // the same for the densities: here Paper takes the length of three numbers as a double, that of two as a float
    private static final double[] DISTANCE_3 = new double[5];
    private static final double[] WEIGHT_3 = new double[5];

    static {
        for (int i = 0; i < WEIGHT_3.length; ++i) {
            final double distance = Math.sqrt(i);
            DISTANCE_3[i] = distance;
            WEIGHT_3[i] = 1.0 / (distance * distance * distance * distance);
        }
        for (int i = 0; i <= FAR; ++i) {
            final double distance = (float)Math.sqrt((float)i); // Mth.length of two floats
            DISTANCE[i] = distance;
            WEIGHT[i] = 1.0 / (distance * distance * distance * distance);
        }
    }

    private final Long2ObjectOpenHashMap<BlendingData> data;
    private final Long2ObjectOpenHashMap<BlendingData> densities;
    // all known heights
    private final int[] cells;
    private final double[] heights;
    private final int count;
    /** The heights in quarts for which all of the chunks have biomes; if they differ from chunk to chunk Paper is asked. */
    private final int minQuartY;
    private final int maxQuartY;
    private final @Nullable BiomeColumn[] biomes = new BiomeColumn[16];
    private final @Nullable DensityColumn[] columns = new DensityColumn[64];

    private record BiomeColumn(int x, int z, @Nullable List<Holder<Biome>> biomes) {
    }

    /**
     * @param fixed the data of the chunks that may have a value for this column, in Paper's order, with the place in it
     * @param near density columns at most 2 cells away
     * @param away the squares of their distances
     */
    private record DensityColumn(int x, int z, BlendingData[] fixed, int[] fixedAt, double[][] near, int[] minY, int[] away) {
    }

    public Blending(final Long2ObjectOpenHashMap<BlendingData> data, final Long2ObjectOpenHashMap<BlendingData> densities) {
        this.data = data;
        this.densities = densities;
        final int[] cells = new int[data.size() * 16 * 2];
        final double[] heights = new double[data.size() * 16];
        final int[] ends = {0, Integer.MIN_VALUE, Integer.MAX_VALUE}; // count, least and greatest quart
        final boolean[] same = {true};
        data.forEach((chunk, old) -> {
            final int minX = ChunkPos.getX(chunk) << 2;
            final int minZ = ChunkPos.getZ(chunk) << 2;
            final double[] own = old.weft$heights();
            for (int i = 0; i < own.length; ++i) {
                if (own[i] != Double.MAX_VALUE) {
                    heights[ends[0]] = own[i];
                    cells[ends[0] * 2] = minX + BlendingData.weft$cellX(i);
                    cells[ends[0]++ * 2 + 1] = minZ + BlendingData.weft$cellZ(i);
                }
            }
            final int from = old.getAreaWithOldGeneration().getMinY() >> 2;
            final int to = old.getAreaWithOldGeneration().getMaxY() >> 2;
            same[0] &= ends[1] == Integer.MIN_VALUE || ends[1] == from && ends[2] == to;
            ends[1] = from;
            ends[2] = to;
        });
        this.cells = cells;
        this.heights = heights;
        this.count = ends[0];
        this.minQuartY = same[0] ? ends[1] : Integer.MAX_VALUE;
        this.maxQuartY = ends[2];
    }

    /** Whether all heights are such as a world can have. */
    public boolean plain() {
        for (int i = 0; i < this.count; ++i) {
            if (!(Math.abs(this.heights[i]) <= 4096.0)) {
                return false;
            }
        }
        return true;
    }

    private record Height(int cellX, int cellZ, double @Nullable [] found) {
    }

    private @Nullable Height last; // alpha and height are asked one after the other

    /** Alpha and height of a cell without a height of its own, or null if none is near. */
    public double @Nullable [] height(final int cellX, final int cellZ) {
        Height height = this.last;
        if (height == null || height.cellX != cellX || height.cellZ != cellZ) {
            this.last = height = new Height(cellX, cellZ, this.compute(cellX, cellZ));
        }
        return height.found;
    }

    private double @Nullable [] compute(final int cellX, final int cellZ) {
        double totalWeight = 0.0;
        double weightedHeights = 0.0;
        int nearest = Integer.MAX_VALUE;
        final int[] cells = this.cells;
        for (int i = 0; i < this.count; ++i) {
            final int dx = cellX - cells[i * 2];
            final int dz = cellZ - cells[i * 2 + 1];
            if (dx < -REACH || dx > REACH || dz < -REACH || dz > REACH) {
                continue;
            }
            final int away = dx * dx + dz * dz;
            if (away <= FAR) {
                nearest = Math.min(nearest, away);
                weightedHeights += this.heights[i] * WEIGHT[away];
                totalWeight += WEIGHT[away];
            }
        }
        if (nearest == Integer.MAX_VALUE) {
            return null;
        }
        final double alpha = Mth.clamp(DISTANCE[nearest] / (REACH + 1), 0.0, 1.0);
        return new double[] {3.0 * alpha * alpha - 2.0 * alpha * alpha * alpha, weightedHeights / totalWeight};
    }

    /** {@code blendDensity} */
    public double density(final int blockX, final int blockY, final int blockZ, final double noise) {
        final int cellX = blockX >> 2;
        final int cellY = blockY / 8;
        final int cellZ = blockZ >> 2;
        final int slot = (cellX & 7) << 3 | cellZ & 7;
        DensityColumn column = this.columns[slot];
        if (column == null || column.x != cellX || column.z != cellZ) {
            this.columns[slot] = column = this.densityColumn(cellX, cellZ);
        }
        for (int i = 0; i < column.fixed.length; ++i) {
            final double fixed = column.fixed[i].weft$density(column.fixedAt[i] >> 3, cellY, column.fixedAt[i] & 7);
            if (fixed != Double.MAX_VALUE) {
                return fixed;
            }
        }
        double totalWeight = 0.0;
        double weighted = 0.0;
        int nearest = Integer.MAX_VALUE;
        for (int i = 0; i < column.near.length; ++i) {
            final double[] values = column.near[i];
            final int y = cellY - column.minY[i];
            final int away = column.away[i];
            if (away == 0 && y >= 1 && y <= values.length) { // the cell below, 2 away; seen from others it is further
                nearest = Math.min(nearest, 4);
                weighted += values[y - 1] * 0.1 * WEIGHT_3[4];
                totalWeight += WEIGHT_3[4];
            }
            if (y >= 0 && y < values.length) {
                nearest = Math.min(nearest, away);
                weighted += values[y] * 0.1 * WEIGHT_3[away];
                totalWeight += WEIGHT_3[away];
            }
        }
        if (nearest == Integer.MAX_VALUE) {
            return noise;
        }
        final double average = weighted / totalWeight;
        final double alpha = Mth.clamp(DISTANCE_3[nearest] / 3.0, 0.0, 1.0);
        return Mth.lerp(alpha, average, noise);
    }

    private DensityColumn densityColumn(final int cellX, final int cellZ) {
        // Blender.getBlendingDataValue: the own chunk, then those of which this is the last cell and one more
        final boolean minX = (cellX & 3) == 0;
        final boolean minZ = (cellZ & 3) == 0;
        final BlendingData[] fixed = new BlendingData[4];
        final int[] fixedAt = new int[4];
        int count = 0;
        for (int i = 0; i < 4; ++i) {
            final int left = i == 1 || i == 2 ? 1 : 0;
            final int up = i == 1 || i == 3 ? 1 : 0;
            if ((left == 0 || minX) && (up == 0 || minZ)) {
                final BlendingData old = this.data.get(ChunkPos.pack((cellX >> 2) - left, (cellZ >> 2) - up));
                if (old != null) {
                    fixed[count] = old;
                    fixedAt[count++] = (cellX & 3) + left * 4 << 3 | (cellZ & 3) + up * 4;
                }
            }
        }
        final int most = this.densities.size() * 16;
        final double[][] near = new double[most][];
        final int[] minY = new int[most];
        final int[] away = new int[most];
        final int[] found = {0};
        this.densities.forEach((chunk, old) -> {
            final int dx = cellX - (ChunkPos.getX(chunk) << 2);
            final int dz = cellZ - (ChunkPos.getZ(chunk) << 2);
            if (dx < -2 || dx > 6 || dz < -2 || dz > 6) { // its cells go from 0 to 4
                return;
            }
            final double[][] columns = old.weft$densities();
            for (int i = 0; i < columns.length; ++i) {
                final int x = dx - BlendingData.weft$cellX(i);
                final int z = dz - BlendingData.weft$cellZ(i);
                if (columns[i] != null && x * x + z * z <= 4) {
                    near[found[0]] = columns[i];
                    minY[found[0]] = old.weft$minCellY();
                    away[found[0]++] = x * x + z * z;
                }
            }
        });
        return new DensityColumn(cellX, cellZ, Arrays.copyOf(fixed, count), fixedAt, Arrays.copyOf(near, found[0]), minY, away);
    }

    /** Whether {@link #biome} knows about this chunk: all of the old chunks have the same height. */
    public boolean knowsBiomes() {
        return this.minQuartY != Integer.MAX_VALUE;
    }

    /** {@code blendBiome}: the biome of an old chunk or null. */
    public @Nullable Holder<Biome> biome(final int quartX, final int quartY, final int quartZ, final NormalNoise shift) {
        if (quartY < this.minQuartY || quartY > this.maxQuartY) {
            return null;
        }
        final int slot = (quartX & 3) << 2 | quartZ & 3;
        BiomeColumn column = this.biomes[slot];
        if (column == null || column.x != quartX || column.z != quartZ) {
            this.biomes[slot] = column = new BiomeColumn(quartX, quartZ, this.nearest(quartX, quartZ, shift));
        }
        return column.biomes == null ? null : column.biomes.get(quartY - this.minQuartY);
    }

    private @Nullable List<Holder<Biome>> nearest(final int quartX, final int quartZ, final NormalNoise shift) {
        final int[] nearest = {FAR + 1};
        @SuppressWarnings("unchecked")
        final List<Holder<Biome>>[] result = new List[1];
        this.data.forEach((chunk, old) -> {
            final int x = quartX - (ChunkPos.getX(chunk) << 2);
            final int z = quartZ - (ChunkPos.getZ(chunk) << 2);
            if (x < -REACH || x > REACH + 4 || z < -REACH || z > REACH + 4) {
                return;
            }
            final List<List<Holder<Biome>>> columns = old.weft$biomes();
            for (int i = 0; i < columns.size(); ++i) {
                if (columns.get(i) != null) {
                    final int dx = x - BlendingData.weft$cellX(i);
                    final int dz = z - BlendingData.weft$cellZ(i);
                    if (dx * dx + dz * dz < nearest[0]) { // of equal ones the first
                        nearest[0] = dx * dx + dz * dz;
                        result[0] = columns.get(i);
                    }
                }
            }
        });
        if (result[0] == null) {
            return null;
        }
        final double shifted = shift.getValue(quartX, 0.0, quartZ) * 12.0;
        final double alpha = Mth.clamp((DISTANCE[nearest[0]] + shifted) / (REACH + 1), 0.0, 1.0);
        return alpha > 0.5 ? null : result[0];
    }
}
